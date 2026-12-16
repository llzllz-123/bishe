package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.HrCandidateItemVO;
import com.bishe.resume.dto.JobDetailVO;
import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * HR Bilateral Intelligence Service:
 * 1. Job-oriented Candidate Smart Ranking (shares the exact same 6-dimension matching engine)
 * 2. Multi-condition Talent Pool Search (normalized skill tags + degree + exp + city + salary + keyword/semantic)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HrCandidateService {
    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final ResumeMapper resumeMapper;
    private final ResumeEducationMapper educationMapper;
    private final ResumeExperienceMapper experienceMapper;
    private final ResumeProjectMapper projectMapper;
    private final ResumeSkillMapper resumeSkillMapper;
    private final MatchResultMapper matchResultMapper;

    private final MatchEngineService matchEngineService;
    private final TalentProfileService talentProfileService;
    private final JobProfileService jobProfileService;
    private final JobService jobService;
    private final SkillNormalizationService skillNormalizationService;
    private final AdminService adminService;
    private final AiGatewayService aiGatewayService;

    /**
     * Ranks all public resumes against an HR's job using the unified 6-dimension matching engine.
     */
    public Map<String, Object> rankCandidatesForJob(
            Long jobId,
            boolean onlyQualified,
            Double minScore,
            int topN,
            CurrentUser hr) {
        long start = System.currentTimeMillis();
        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "岗位不存在");
        if (!"ADMIN".equals(hr.getRole()) && !Objects.equals(job.getHrUserId(), hr.getUserId())) {
            throw new BusinessException(403, "仅可查看自己发布岗位的匹配候选人");
        }

        int limit = Math.max(1, Math.min(topN <= 0 ? 20 : topN, 100));
        boolean mockFailure = adminService.isMockAiFailure();
        List<JobSkill> jSkills = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, jobId));

        if (!mockFailure) {
            jobProfileService.ensureJobEmbedding(job, jSkills);
        } else if (job.getContentHash() == null || job.getContentHash().isBlank()) {
            job.setContentHash(JsonUtil.sha256(jobProfileService.buildJobSemanticText(job, jSkills)));
        }

        List<Resume> publicResumes = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                .eq(Resume::getIsPublic, 1)
                .orderByDesc(Resume::getUpdatedAt));

        MatchEngineService.WeightConfig weights = matchEngineService.loadNormalizedWeights();

        if (publicResumes.isEmpty()) {
            JobDetailVO jobDetail = jobService.enrichJobs(List.of(job), hr).get(0);
            Map<String, Object> emptyResp = new LinkedHashMap<>();
            emptyResp.put("jobDetail", jobDetail);
            emptyResp.put("weights", weights.toMap());
            emptyResp.put("totalPublicResumes", 0);
            emptyResp.put("matchedCount", 0);
            emptyResp.put("degraded", mockFailure);
            emptyResp.put("degradedReason", mockFailure ? "系统处于 AI 故障降级模式：语义维度已切换为规则与词典评分" : "");
            emptyResp.put("elapsedMs", System.currentTimeMillis() - start);
            emptyResp.put("items", List.of());
            return emptyResp;
        }

        // Batch-load all 4 child tables in 4 IN queries instead of 4*N N+1 queries
        Set<Long> rids = publicResumes.stream().map(Resume::getId).collect(Collectors.toSet());
        Map<Long, List<ResumeEducation>> eduMap = educationMapper.selectList(
                new LambdaQueryWrapper<ResumeEducation>().in(ResumeEducation::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeEducation::getResumeId));
        Map<Long, List<ResumeExperience>> expMap = experienceMapper.selectList(
                new LambdaQueryWrapper<ResumeExperience>().in(ResumeExperience::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeExperience::getResumeId));
        Map<Long, List<ResumeProject>> projMap = projectMapper.selectList(
                new LambdaQueryWrapper<ResumeProject>().in(ResumeProject::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeProject::getResumeId));
        Map<Long, List<ResumeSkill>> skillMap = resumeSkillMapper.selectList(
                new LambdaQueryWrapper<ResumeSkill>().in(ResumeSkill::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeSkill::getResumeId));

        Map<Long, MatchResult> existingByResume = matchResultMapper.selectList(
                new LambdaQueryWrapper<MatchResult>().eq(MatchResult::getJobId, jobId)
        ).stream().collect(Collectors.toMap(MatchResult::getResumeId, m -> m, (a, b) -> a));

        float[] preParsedJobVec = mockFailure ? null : JobProfileService.parseVector(job.getEmbeddingJson());
        boolean anyDegraded = mockFailure;
        List<HrCandidateItemVO> candidates = new ArrayList<>();

        for (Resume r : publicResumes) {
            MatchEngineService.ResumeBundle bundle = matchEngineService.buildResumeBundle(
                    r,
                    eduMap.getOrDefault(r.getId(), List.of()),
                    expMap.getOrDefault(r.getId(), List.of()),
                    projMap.getOrDefault(r.getId(), List.of()),
                    skillMap.getOrDefault(r.getId(), List.of())
            );
            MatchItemVO match = matchEngineService.computePairMatch(
                    bundle, job, jSkills, preParsedJobVec, weights, mockFailure, existingByResume.get(r.getId()));
            if (match.isDegraded()) anyDegraded = true;
            if (onlyQualified && !match.isQualified()) continue;
            if (minScore != null && match.getTotalScore() < minScore) continue;

            HrCandidateItemVO item = toCandidateVO(bundle, match);
            candidates.add(item);
        }

        candidates.sort(Comparator.comparingDouble((HrCandidateItemVO c) -> c.getMatch().getTotalScore()).reversed()
                .thenComparing(Comparator.comparingDouble((HrCandidateItemVO c) -> c.getMatch().getSkillScore()).reversed()));

        List<HrCandidateItemVO> topList = candidates.size() > limit
                ? new ArrayList<>(candidates.subList(0, limit))
                : candidates;

        JobDetailVO jobDetail = jobService.enrichJobs(List.of(job), hr).get(0);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jobDetail", jobDetail);
        resp.put("weights", weights.toMap());
        resp.put("totalPublicResumes", publicResumes.size());
        resp.put("matchedCount", candidates.size());
        resp.put("degraded", anyDegraded);
        resp.put("degradedReason", mockFailure ? "系统处于 AI 故障降级模式：语义维度已切换为规则与词典评分" : "");
        resp.put("elapsedMs", System.currentTimeMillis() - start);
        resp.put("items", topList);
        return resp;
    }

    /**
     * Multi-condition Talent Pool Search across all public resumes.
     */
    public Map<String, Object> searchTalentPool(
            String keyword,
            List<String> rawSkills,
            String skillMatchMode,
            Integer minDegreeLevel,
            Double minExpYears,
            Double maxExpYears,
            String city,
            Integer maxSalary,
            String jobType,
            String sortBy,
            Integer page,
            Integer size) {
        long start = System.currentTimeMillis();
        int pageNum = (page == null || page < 1) ? 1 : page;
        int pageSize = (size == null || size < 1 || size > 100) ? 50 : size;

        String filterCity = cleanCity(city);
        String filterJobType = (jobType == null || jobType.isBlank() || "ALL".equalsIgnoreCase(jobType))
                ? "" : jobType.trim().toUpperCase(Locale.ROOT);

        // Push scalar filters down to SQL before batch-loading child records
        LambdaQueryWrapper<Resume> qw = new LambdaQueryWrapper<Resume>()
                .eq(Resume::getIsPublic, 1);
        if (minDegreeLevel != null && minDegreeLevel > 0) {
            qw.ge(Resume::getHighestDegreeLevel, minDegreeLevel);
        }
        if (minExpYears != null && minExpYears > 0) {
            qw.ge(Resume::getTotalExpYears, minExpYears - 0.01);
        }
        if (maxExpYears != null && maxExpYears > 0) {
            qw.le(Resume::getTotalExpYears, maxExpYears + 0.01);
        }
        if (!filterCity.isEmpty()) {
            qw.and(w -> w.like(Resume::getExpectedCity, filterCity)
                    .or().like(Resume::getCurrentCity, filterCity));
        }
        if (maxSalary != null && maxSalary > 0) {
            qw.and(w -> w.isNull(Resume::getExpectedSalaryMin)
                    .or().le(Resume::getExpectedSalaryMin, maxSalary));
        }
        if (!filterJobType.isEmpty()) {
            qw.eq(Resume::getJobType, filterJobType);
        }
        qw.orderByDesc(Resume::getUpdatedAt);

        List<Resume> publicResumes = resumeMapper.selectList(qw);

        if (publicResumes.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("total", 0);
            empty.put("page", pageNum);
            empty.put("size", pageSize);
            empty.put("items", List.of());
            empty.put("normalizedSkills", List.of());
            empty.put("semanticSearchUsed", false);
            empty.put("elapsedMs", System.currentTimeMillis() - start);
            return empty;
        }

        Set<Long> rids = publicResumes.stream().map(Resume::getId).collect(Collectors.toSet());
        Map<Long, List<ResumeEducation>> eduMap = educationMapper.selectList(
                new LambdaQueryWrapper<ResumeEducation>().in(ResumeEducation::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeEducation::getResumeId));
        Map<Long, List<ResumeExperience>> expMap = experienceMapper.selectList(
                new LambdaQueryWrapper<ResumeExperience>().in(ResumeExperience::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeExperience::getResumeId));
        Map<Long, List<ResumeProject>> projMap = projectMapper.selectList(
                new LambdaQueryWrapper<ResumeProject>().in(ResumeProject::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeProject::getResumeId));
        Map<Long, List<ResumeSkill>> skillMap = resumeSkillMapper.selectList(
                new LambdaQueryWrapper<ResumeSkill>().in(ResumeSkill::getResumeId, rids)
        ).stream().collect(Collectors.groupingBy(ResumeSkill::getResumeId));

        // Normalize filter skills via standard skill dictionary
        List<String> targetSkills = new ArrayList<>();
        if (rawSkills != null) {
            for (String s : rawSkills) {
                if (s != null && !s.isBlank()) {
                    String norm = skillNormalizationService.normalize(s).getNormalizedName();
                    if (!norm.isBlank() && !targetSkills.contains(norm)) {
                        targetSkills.add(norm);
                    }
                }
            }
        }
        boolean requireAllSkills = "ALL".equalsIgnoreCase(skillMatchMode);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);

        // Optional semantic vector query if keyword is given and AI is healthy
        float[] queryVec = null;
        boolean semanticSearchUsed = false;
        if (!kw.isBlank() && !adminService.isMockAiFailure()) {
            queryVec = aiGatewayService.embedText("招聘候选人检索:" + keyword.trim());
            semanticSearchUsed = (queryVec != null && queryVec.length > 0);
        }

        record ScoredCandidate(HrCandidateItemVO vo, double relevance, long updatedEpoch) {}
        List<ScoredCandidate> matched = new ArrayList<>();

        for (Resume r : publicResumes) {
            if (minDegreeLevel != null && minDegreeLevel > 0) {
                int rDeg = r.getHighestDegreeLevel() == null ? 0 : r.getHighestDegreeLevel();
                if (rDeg < minDegreeLevel) continue;
            }
            double rExp = r.getTotalExpYears() == null ? 0.0 : r.getTotalExpYears().doubleValue();
            if (minExpYears != null && rExp + 0.01 < minExpYears) continue;
            if (maxExpYears != null && maxExpYears > 0 && rExp - 0.01 > maxExpYears) continue;
            if (!filterCity.isEmpty()) {
                String ec = cleanCity(r.getExpectedCity());
                String cc = cleanCity(r.getCurrentCity());
                if (!filterCity.equals(ec) && !filterCity.equals(cc)) continue;
            }
            if (maxSalary != null && maxSalary > 0) {
                int sMin = r.getExpectedSalaryMin() == null ? 0 : r.getExpectedSalaryMin();
                if (sMin > maxSalary) continue;
            }
            if (!filterJobType.isEmpty() && !filterJobType.equalsIgnoreCase(r.getJobType())) {
                continue;
            }

            List<ResumeSkill> rSkills = skillMap.getOrDefault(r.getId(), Collections.emptyList());
            List<ResumeEducation> rEdus = eduMap.getOrDefault(r.getId(), Collections.emptyList());
            List<ResumeExperience> rExps = expMap.getOrDefault(r.getId(), Collections.emptyList());
            List<ResumeProject> rProjs = projMap.getOrDefault(r.getId(), Collections.emptyList());

            Set<String> candSkillLower = rSkills.stream()
                    .map(s -> s.getNormalizedName().trim().toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet());

            // Skill multi-select filtering
            int skillHits = 0;
            if (!targetSkills.isEmpty()) {
                for (String ts : targetSkills) {
                    if (candSkillLower.contains(ts.toLowerCase(Locale.ROOT))) {
                        skillHits++;
                    }
                }
                if (requireAllSkills && skillHits < targetSkills.size()) continue;
                if (!requireAllSkills && skillHits == 0) continue;
            }

            // Keyword + optional semantic matching
            double kwScore = 0.0;
            if (!kw.isBlank()) {
                String fullText = buildSearchableText(r, rEdus, rExps, rProjs, rSkills);
                boolean directHit = true;
                String[] parts = kw.split("\\s+");
                int partHits = 0;
                for (String part : parts) {
                    if (part.isBlank()) continue;
                    if (fullText.contains(part)) {
                        partHits++;
                    } else {
                        directHit = false;
                    }
                }
                double textRatio = parts.length == 0 ? 0.0 : (double) partHits / parts.length;
                double semBoost = 0.0;
                if (semanticSearchUsed) {
                    float[] rVec = JobProfileService.parseVector(r.getEmbeddingJson());
                    Double cos = JobProfileService.cosineSimilarity(queryVec, rVec);
                    if (cos != null) {
                        semBoost = Math.max(0.0, (cos - 0.45) / 0.40) * 100.0;
                    }
                }
                // Keep candidate if keyword hits text OR strong semantic match (>= 48)
                if (!directHit && textRatio == 0.0 && semBoost < 48.0) {
                    continue;
                }
                kwScore = textRatio * 70.0 + semBoost * 0.45;
            }

            MatchEngineService.ResumeBundle bundle = new MatchEngineService.ResumeBundle();
            bundle.setResume(r);
            bundle.setEducations(rEdus);
            bundle.setExperiences(rExps);
            bundle.setProjects(rProjs);
            bundle.setSkills(rSkills);

            HrCandidateItemVO vo = toCandidateVO(bundle, null);
            double relevance = skillHits * 25.0 + kwScore + (r.getCompletenessScore() == null ? 60 : r.getCompletenessScore()) * 0.2;
            long epoch = r.getUpdatedAt() == null ? 0L : r.getUpdatedAt().toEpochSecond(java.time.ZoneOffset.ofHours(8));
            matched.add(new ScoredCandidate(vo, relevance, epoch));
        }

        String sort = sortBy == null ? "relevance" : sortBy.trim().toLowerCase(Locale.ROOT);
        switch (sort) {
            case "completeness" -> matched.sort(Comparator.comparingInt((ScoredCandidate c) ->
                    c.vo().getCompletenessScore() == null ? 0 : c.vo().getCompletenessScore()).reversed());
            case "experience" -> matched.sort(Comparator.comparingDouble((ScoredCandidate c) ->
                    c.vo().getTotalExpYears() == null ? 0.0 : c.vo().getTotalExpYears().doubleValue()).reversed());
            case "latest" -> matched.sort(Comparator.comparingLong(ScoredCandidate::updatedEpoch).reversed());
            default -> matched.sort(Comparator.comparingDouble(ScoredCandidate::relevance).reversed());
        }

        int total = matched.size();
        int fromIdx = Math.min((pageNum - 1) * pageSize, total);
        int toIdx = Math.min(fromIdx + pageSize, total);
        List<HrCandidateItemVO> pagedItems = matched.subList(fromIdx, toIdx).stream()
                .map(ScoredCandidate::vo).toList();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("total", total);
        resp.put("page", pageNum);
        resp.put("size", pageSize);
        resp.put("normalizedSkills", targetSkills);
        resp.put("semanticSearchUsed", semanticSearchUsed);
        resp.put("elapsedMs", System.currentTimeMillis() - start);
        resp.put("items", pagedItems);
        return resp;
    }

    private HrCandidateItemVO toCandidateVO(MatchEngineService.ResumeBundle bundle, MatchItemVO match) {
        Resume r = bundle.getResume();
        HrCandidateItemVO vo = new HrCandidateItemVO();
        vo.setResumeId(r.getId());
        vo.setUserId(r.getUserId());
        vo.setTitle(r.getTitle());
        vo.setCandidateName(r.getCandidateName());
        vo.setGender(r.getGender());
        vo.setAge(r.getAge());
        vo.setCurrentCity(r.getCurrentCity());
        vo.setExpectedCity(r.getExpectedCity());
        vo.setExpectedPosition(r.getExpectedPosition());
        vo.setExpectedSalaryMin(r.getExpectedSalaryMin());
        vo.setExpectedSalaryMax(r.getExpectedSalaryMax());
        vo.setJobType(r.getJobType());
        vo.setHighestDegreeLevel(r.getHighestDegreeLevel());
        vo.setHighestDegreeName(r.getHighestDegreeName());
        vo.setGraduationYear(r.getGraduationYear());
        vo.setTotalExpYears(r.getTotalExpYears());
        vo.setCompletenessScore(r.getCompletenessScore());
        vo.setProfileSummary(r.getProfileSummary());
        vo.setHasEmbedding(r.getEmbeddingJson() != null && r.getEmbeddingJson().length() >= 20);
        vo.setSemanticTags(JsonUtil.parseStringList(r.getSemanticTagsJson()));
        vo.setSkills(bundle.getSkills().stream().map(ResumeSkill::getNormalizedName).distinct().toList());
        if (!bundle.getEducations().isEmpty()) {
            ResumeEducation edu = bundle.getEducations().get(0);
            vo.setSchoolName(edu.getSchoolName());
            vo.setMajor(edu.getMajor());
        }
        vo.setMatch(match);
        return vo;
    }

    private String buildSearchableText(
            Resume r,
            List<ResumeEducation> edus,
            List<ResumeExperience> exps,
            List<ResumeProject> projs,
            List<ResumeSkill> skills) {
        StringBuilder sb = new StringBuilder();
        sb.append(nvl(r.getCandidateName())).append(' ')
          .append(nvl(r.getExpectedPosition())).append(' ')
          .append(nvl(r.getExpectedCity())).append(' ')
          .append(nvl(r.getProfileSummary())).append(' ')
          .append(nvl(r.getSelfSummary())).append(' ')
          .append(nvl(r.getSemanticTagsJson())).append(' ');
        for (ResumeEducation e : edus) {
            sb.append(nvl(e.getSchoolName())).append(' ').append(nvl(e.getMajor())).append(' ');
        }
        for (ResumeExperience ex : exps) {
            sb.append(nvl(ex.getCompanyName())).append(' ').append(nvl(ex.getJobTitle())).append(' ').append(nvl(ex.getDescription())).append(' ');
        }
        for (ResumeProject p : projs) {
            sb.append(nvl(p.getProjectName())).append(' ').append(nvl(p.getTechStack())).append(' ').append(nvl(p.getDescription())).append(' ');
        }
        for (ResumeSkill s : skills) {
            sb.append(nvl(s.getNormalizedName())).append(' ').append(nvl(s.getRawName())).append(' ');
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private String cleanCity(String c) {
        if (c == null) return "";
        String t = c.trim().replace("市", "");
        return "全部".equals(t) ? "" : t;
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }
}
