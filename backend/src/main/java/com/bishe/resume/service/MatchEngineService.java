package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.JobDetailVO;
import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.dto.RecommendationResponseVO;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Core Four-Stage Six-Dimension Bilingual Job-Resume Matching Engine:
 * Stage 1: Recall & Filtering (PUBLISHED jobs, exclude DISLIKE / already applied, optional facet filters)
 * Stage 2: Soft & Hard Constraints (Degree/Experience penalty + explicit warnings + optional onlyQualified switch)
 * Stage 3: Configurable 6-Dimension Weighted Ranking (Semantic bge-m3 cosine + Skill + Experience + Education + City + Salary)
 * Stage 4: Persistence, Redis Caching, On-Demand Grounded AI Explanation & Graceful Degradation
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatchEngineService {
    private static final Duration REC_CACHE_TTL = Duration.ofMinutes(10);

    private static final List<Set<String>> CITY_CLUSTERS = List.of(
            Set.of("广州", "深圳", "佛山", "东莞", "珠海", "中山", "惠州"),
            Set.of("上海", "杭州", "南京", "苏州", "无锡", "宁波"),
            Set.of("北京", "天津"),
            Set.of("成都", "重庆"),
            Set.of("武汉", "长沙"),
            Set.of("厦门", "福州")
    );

    private final ResumeMapper resumeMapper;
    private final ResumeEducationMapper educationMapper;
    private final ResumeExperienceMapper experienceMapper;
    private final ResumeProjectMapper projectMapper;
    private final ResumeSkillMapper resumeSkillMapper;
    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final MatchResultMapper matchResultMapper;
    private final UserJobBehaviorMapper behaviorMapper;
    private final JobApplicationMapper applicationMapper;
    private final SysConfigMapper sysConfigMapper;

    private final TalentProfileService talentProfileService;
    private final JobProfileService jobProfileService;
    private final JobService jobService;
    private final AdminService adminService;
    private final AiGatewayService aiGatewayService;
    private final SkillNormalizationService skillNormalizationService;
    private final StringRedisTemplate redisTemplate;

    @Data
    public static class WeightConfig {
        private double semantic = 0.35;
        private double skill = 0.35;
        private double experience = 0.15;
        private double education = 0.08;
        private double city = 0.04;
        private double salary = 0.03;

        public Map<String, Double> toMap() {
            Map<String, Double> map = new LinkedHashMap<>();
            map.put("semantic", round4(semantic));
            map.put("skill", round4(skill));
            map.put("experience", round4(experience));
            map.put("education", round4(education));
            map.put("city", round4(city));
            map.put("salary", round4(salary));
            return map;
        }

        public String signature() {
            return String.format("%.3f_%.3f_%.3f_%.3f_%.3f_%.3f",
                    semantic, skill, experience, education, city, salary);
        }
    }

    @Data
    public static class ResumeBundle {
        private Resume resume;
        private List<ResumeEducation> educations;
        private List<ResumeExperience> experiences;
        private List<ResumeProject> projects;
        private List<ResumeSkill> skills;
        private float[] vector;
        private Map<String, Double> candSkillProfMap;
        private String expAndProjTextLower;
        private Set<String> expAndProjSkillsLower;
    }

    /**
     * Student Top-N Job Recommendations.
     */
    public RecommendationResponseVO recommendJobsForStudent(
            Long resumeId,
            String city,
            String jobType,
            String categoryGroup,
            String category,
            boolean onlyQualified,
            int topN,
            boolean forceRefresh,
            CurrentUser currentUser) {
        long start = System.currentTimeMillis();
        int limit = Math.max(1, Math.min(topN <= 0 ? 12 : topN, 50));

        Resume resume = resolveStudentResume(resumeId, currentUser);
        if (resume == null) {
            throw new BusinessException(400, "您还没有简历，请先上传解析或创建一份简历后再查看智能推荐");
        }
        assertCanAccessResume(resume, currentUser);

        boolean mockFailure = adminService.isMockAiFailure();
        // Ensure resume hash & bge-m3 embedding when not in mock-failure mode
        if (!mockFailure && (resume.getContentHash() == null || resume.getContentHash().isBlank()
                || resume.getEmbeddingJson() == null || resume.getEmbeddingJson().length() < 20)) {
            talentProfileService.rebuildProfileEmbeddingAndCache(resume.getId());
            resume = resumeMapper.selectById(resume.getId());
        } else if (resume.getContentHash() == null || resume.getContentHash().isBlank()) {
            talentProfileService.rebuildProfileEmbeddingAndCache(resume.getId());
            resume = resumeMapper.selectById(resume.getId());
        }

        WeightConfig weights = loadNormalizedWeights();
        String normCity = normalizeFilter(city);
        String normJobType = normalizeFilter(jobType);
        String normCategoryGroup = normalizeFilter(categoryGroup);
        String normCategory = normalizeFilter(category);

        String cacheKey = buildRecCacheKey(
                resume.getId(), resume.getContentHash(), weights.signature(),
                mockFailure, onlyQualified, normCity, normJobType, normCategoryGroup, normCategory, limit);

        if (!forceRefresh) {
            try {
                String cached = redisTemplate.opsForValue().get(cacheKey);
                if (cached != null && !cached.isBlank()) {
                    RecommendationResponseVO vo = JsonUtil.fromJson(cached, RecommendationResponseVO.class);
                    if (vo != null) {
                        vo.setCacheHit(true);
                        vo.setElapsedMs(System.currentTimeMillis() - start);
                        return vo;
                    }
                }
            } catch (Exception e) {
                log.warn("Redis read skipped for recommendations: {}", e.getMessage());
            }
        }

        ResumeBundle bundle = loadResumeBundle(resume);

        // Stage 1: Recall published jobs & exclude DISLIKE / already applied
        LambdaQueryWrapper<Job> jobQw = new LambdaQueryWrapper<Job>()
                .eq(Job::getStatus, "PUBLISHED");
        if (!normCity.isEmpty()) jobQw.eq(Job::getCity, normCity);
        if (!normJobType.isEmpty()) jobQw.eq(Job::getJobType, normJobType.toUpperCase(Locale.ROOT));
        if (!normCategoryGroup.isEmpty()) jobQw.eq(Job::getCategoryGroup, normCategoryGroup);
        if (!normCategory.isEmpty()) jobQw.eq(Job::getCategory, normCategory);

        List<Job> publishedJobs = jobMapper.selectList(jobQw);

        Set<Long> dislikedJobIds = behaviorMapper.selectList(new LambdaQueryWrapper<UserJobBehavior>()
                        .eq(UserJobBehavior::getUserId, resume.getUserId())
                        .eq(UserJobBehavior::getAction, "DISLIKE"))
                .stream().map(UserJobBehavior::getJobId).collect(Collectors.toSet());

        Set<Long> appliedJobIds = applicationMapper.selectList(new LambdaQueryWrapper<JobApplication>()
                        .eq(JobApplication::getStudentUserId, resume.getUserId()))
                .stream().map(JobApplication::getJobId).collect(Collectors.toSet());

        List<Job> recalledJobs = new ArrayList<>();
        int filteredOut = 0;
        for (Job j : publishedJobs) {
            if (dislikedJobIds.contains(j.getId()) || appliedJobIds.contains(j.getId())) {
                filteredOut++;
            } else {
                recalledJobs.add(j);
            }
        }

        RecommendationResponseVO resp = new RecommendationResponseVO();
        resp.setResumeId(resume.getId());
        resp.setResumeTitle(resume.getTitle());
        resp.setCandidateName(resume.getCandidateName());
        resp.setWeights(weights.toMap());
        resp.setTotalJobsEvaluated(recalledJobs.size());

        if (recalledJobs.isEmpty()) {
            resp.setFilteredOutCount(filteredOut);
            resp.setReturnedCount(0);
            resp.setDegraded(mockFailure || bundle.getVector() == null);
            resp.setDegradedReason(mockFailure ? "系统处于 AI 故障降级演示模式（已切换规则与词典匹配）" : "");
            resp.setCacheHit(false);
            resp.setElapsedMs(System.currentTimeMillis() - start);
            return resp;
        }

        Set<Long> jobIds = recalledJobs.stream().map(Job::getId).collect(Collectors.toSet());
        Map<Long, List<JobSkill>> jobSkillMap = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>().in(JobSkill::getJobId, jobIds)
        ).stream().collect(Collectors.groupingBy(JobSkill::getJobId));

        // Ensure job embeddings lazily (skipped when mockFailure=true)
        if (!mockFailure) {
            jobProfileService.ensurePublishedJobEmbeddings(recalledJobs, jobSkillMap);
        } else {
            // Still make sure contentHash is populated
            for (Job j : recalledJobs) {
                if (j.getContentHash() == null || j.getContentHash().isBlank()) {
                    j.setContentHash(JsonUtil.sha256(jobProfileService.buildJobSemanticText(
                            j, jobSkillMap.getOrDefault(j.getId(), List.of()))));
                }
            }
        }

        // Preload existing match_result rows for this resume to preserve cached AI explanations
        Map<Long, MatchResult> existingResults = matchResultMapper.selectList(
                new LambdaQueryWrapper<MatchResult>()
                        .eq(MatchResult::getResumeId, resume.getId())
                        .in(MatchResult::getJobId, jobIds)
        ).stream().collect(Collectors.toMap(MatchResult::getJobId, m -> m, (a, b) -> a));

        boolean anyDegraded = mockFailure || bundle.getVector() == null;
        List<MatchItemVO> scored = new ArrayList<>();
        Map<Long, Job> jobById = new HashMap<>();

        for (Job job : recalledJobs) {
            jobById.put(job.getId(), job);
            List<JobSkill> jSkills = jobSkillMap.getOrDefault(job.getId(), Collections.emptyList());
            MatchItemVO item = computePairMatch(bundle, job, jSkills, weights, mockFailure, existingResults.get(job.getId()));
            if (item.isDegraded()) anyDegraded = true;
            if (onlyQualified && !item.isQualified()) {
                filteredOut++;
                continue;
            }
            scored.add(item);
        }

        // Sort descending by totalScore, then skillScore, then semanticScore
        scored.sort(Comparator.comparingDouble(MatchItemVO::getTotalScore).reversed()
                .thenComparing(Comparator.comparingDouble(MatchItemVO::getSkillScore).reversed())
                .thenComparing(Comparator.comparingDouble(MatchItemVO::getSemanticScore).reversed()));

        List<MatchItemVO> topItems = scored.size() > limit ? new ArrayList<>(scored.subList(0, limit)) : scored;

        // Persist top-N match results & enrich JobDetailVO (note: enrichJobs clears embeddingJson on Job objects!)
        List<Job> topJobs = topItems.stream().map(it -> jobById.get(it.getJobId())).filter(Objects::nonNull).toList();
        Map<Long, JobDetailVO> detailMap = jobService.enrichJobs(topJobs, currentUser)
                .stream().collect(Collectors.toMap(v -> v.getJob().getId(), v -> v));

        for (MatchItemVO item : topItems) {
            Job job = jobById.get(item.getJobId());
            upsertMatchResult(item, resume.getContentHash(), job == null ? "" : job.getContentHash(), existingResults.get(item.getJobId()));
            item.setJobDetail(detailMap.get(item.getJobId()));
        }

        resp.setFilteredOutCount(filteredOut);
        resp.setReturnedCount(topItems.size());
        resp.setDegraded(anyDegraded);
        if (mockFailure) {
            resp.setDegradedReason("管理员已开启 AI 故障降级演示开关：语义维度已自动降级为技能与关键词匹配评分");
        } else if (anyDegraded) {
            resp.setDegradedReason("本地 Ollama bge-m3 向量服务暂不可用，部分岗位已自动降级为规则与词典评分");
        } else {
            resp.setDegradedReason("");
        }
        resp.setCacheHit(false);
        resp.setItems(topItems);
        resp.setElapsedMs(System.currentTimeMillis() - start);

        try {
            redisTemplate.opsForValue().set(cacheKey, JsonUtil.toJson(resp), REC_CACHE_TTL);
        } catch (Exception e) {
            log.warn("Redis write skipped for recommendations: {}", e.getMessage());
        }
        return resp;
    }

    /**
     * Evaluates a single (resumeId, jobId) pair on demand (used by Advice view, Job Plaza, and HR candidate detail).
     */
    public MatchItemVO evaluateSinglePair(Long resumeId, Long jobId, CurrentUser currentUser) {
        Resume resume = resumeMapper.selectById(resumeId);
        if (resume == null) throw new BusinessException(404, "简历不存在");
        assertCanAccessResume(resume, currentUser);

        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "岗位不存在");

        boolean mockFailure = adminService.isMockAiFailure();
        if (!mockFailure && (resume.getContentHash() == null || resume.getContentHash().isBlank()
                || resume.getEmbeddingJson() == null || resume.getEmbeddingJson().length() < 20)) {
            talentProfileService.rebuildProfileEmbeddingAndCache(resume.getId());
            resume = resumeMapper.selectById(resume.getId());
        }
        List<JobSkill> jSkills = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, jobId));
        if (!mockFailure) {
            jobProfileService.ensureJobEmbedding(job, jSkills);
        } else if (job.getContentHash() == null || job.getContentHash().isBlank()) {
            job.setContentHash(JsonUtil.sha256(jobProfileService.buildJobSemanticText(job, jSkills)));
        }

        ResumeBundle bundle = loadResumeBundle(resume);
        WeightConfig weights = loadNormalizedWeights();
        MatchResult existing = matchResultMapper.selectOne(new LambdaQueryWrapper<MatchResult>()
                .eq(MatchResult::getResumeId, resumeId)
                .eq(MatchResult::getJobId, jobId));

        MatchItemVO item = computePairMatch(bundle, job, jSkills, weights, mockFailure, existing);
        upsertMatchResult(item, resume.getContentHash(), job.getContentHash(), existing);
        item.setJobDetail(jobService.enrichJobs(List.of(job), currentUser).get(0));
        return item;
    }

    /**
     * On-demand grounded AI Deep Match Explanation (with anti-hallucination constraints, MySQL cache & degradation).
     */
    public MatchItemVO explainMatch(Long resumeId, Long jobId, boolean forceRefresh, CurrentUser currentUser) {
        Resume resume = resumeMapper.selectById(resumeId);
        if (resume == null) throw new BusinessException(404, "简历不存在");
        assertCanAccessResume(resume, currentUser);

        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "岗位不存在");

        boolean mockFailure = adminService.isMockAiFailure();
        if (!mockFailure && (resume.getContentHash() == null || resume.getContentHash().isBlank()
                || resume.getEmbeddingJson() == null || resume.getEmbeddingJson().length() < 20)) {
            talentProfileService.rebuildProfileEmbeddingAndCache(resume.getId());
            resume = resumeMapper.selectById(resume.getId());
        }
        List<JobSkill> jSkills = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, jobId));
        if (!mockFailure) {
            jobProfileService.ensureJobEmbedding(job, jSkills);
        } else if (job.getContentHash() == null || job.getContentHash().isBlank()) {
            job.setContentHash(JsonUtil.sha256(jobProfileService.buildJobSemanticText(job, jSkills)));
        }

        ResumeBundle bundle = loadResumeBundle(resume);
        WeightConfig weights = loadNormalizedWeights();
        MatchResult existing = matchResultMapper.selectOne(new LambdaQueryWrapper<MatchResult>()
                .eq(MatchResult::getResumeId, resumeId)
                .eq(MatchResult::getJobId, jobId));

        MatchItemVO item = computePairMatch(bundle, job, jSkills, weights, mockFailure, existing);

        // Return cached DeepSeek/Ollama explanation if hashes match and not forced & not in mock failure mode
        boolean validCache = !forceRefresh
                && !mockFailure
                && existing != null
                && existing.getAiExplanation() != null && !existing.getAiExplanation().isBlank()
                && Objects.equals(existing.getResumeHash(), resume.getContentHash())
                && Objects.equals(existing.getJobHash(), job.getContentHash())
                && (existing.getDegraded() == null || existing.getDegraded() == 0);

        if (validCache) {
            item.setAiExplanation(existing.getAiExplanation());
            item.setAiModel(existing.getAiModel());
            item.setAiExplanationCached(true);
            item.setJobDetail(jobService.enrichJobs(List.of(job), currentUser).get(0));
            return item;
        }

        // Generate fresh grounded AI explanation
        String prompt = buildGroundedExplainPrompt(bundle, job, item);
        AiGatewayService.ChatCallResult llm = aiGatewayService.callTextLlm(prompt);
        if (llm.getText() != null && !llm.getText().isBlank()) {
            item.setAiExplanation(llm.getText());
            item.setAiModel(llm.getModelUsed());
            item.setDegraded(item.isDegraded() || llm.isDegraded());
            item.setAiExplanationCached(false);
        } else {
            item.setAiExplanation(buildTemplateExplanation(bundle, job, item, llm.isMockFailure()));
            item.setAiModel(llm.getModelUsed());
            item.setDegraded(true);
            item.setAiExplanationCached(false);
        }

        upsertMatchResult(item, resume.getContentHash(), job.getContentHash(), existing);
        jobProfileService.evictResumeMatchCaches(resumeId);
        item.setJobDetail(jobService.enrichJobs(List.of(job), currentUser).get(0));
        return item;
    }

    /**
     * Reusable core scoring kernel shared by Student Job Recommendation and HR Candidate Ranking.
     */
    public MatchItemVO computePairMatch(
            ResumeBundle bundle,
            Job job,
            List<JobSkill> jSkills,
            WeightConfig weights,
            boolean mockFailure,
            MatchResult existingCached) {
        return computePairMatch(bundle, job, jSkills, null, weights, mockFailure, existingCached);
    }

    public MatchItemVO computePairMatch(
            ResumeBundle bundle,
            Job job,
            List<JobSkill> jSkills,
            float[] preParsedJobVec,
            WeightConfig weights,
            boolean mockFailure,
            MatchResult existingCached) {
        Resume r = bundle.getResume();
        MatchItemVO vo = new MatchItemVO();
        vo.setResumeId(r.getId());
        vo.setJobId(job.getId());

        // --- Stage 2: Soft/Hard Constraints ---
        double degPenalty = 1.0;
        double expPenalty = 1.0;
        List<String> warnings = new ArrayList<>();

        int rDeg = r.getHighestDegreeLevel() == null ? 2 : r.getHighestDegreeLevel();
        int jDeg = job.getDegreeLevel() == null ? 2 : job.getDegreeLevel();
        if (rDeg < jDeg) {
            int gap = jDeg - rDeg;
            degPenalty = gap == 1 ? 0.75 : 0.58;
            warnings.add(String.format("学历差距：岗位要求%s及以上，当前简历为%s（已降权×%.2f）",
                    JobService.degreeLevelToName(jDeg), JobService.degreeLevelToName(rDeg), degPenalty));
        }

        double rExp = r.getTotalExpYears() == null ? 0.0 : r.getTotalExpYears().doubleValue();
        int jExpMin = job.getExpMinYears() == null ? 0 : job.getExpMinYears();
        if (jExpMin > 0 && rExp + 0.01 < jExpMin) {
            double gap = jExpMin - rExp;
            expPenalty = gap <= 1.0 ? 0.82 : (gap <= 2.0 ? 0.70 : 0.60);
            warnings.add(String.format("经验差距：岗位要求至少%d年经验，当前简历为%.1f年（已降权×%.2f）",
                    jExpMin, rExp, expPenalty));
        }

        double penalty = Math.max(0.48, round2(degPenalty * expPenalty));
        vo.setConstraintPenalty(penalty);
        vo.setQualified(warnings.isEmpty());
        vo.setConstraintWarnings(warnings);

        // --- Stage 3: Six-Dimension Scores ---
        // Dim 2: Skill Match (compute first so we can reuse matched/missing info)
        SkillMatchCalc skillCalc = computeSkillDimension(bundle, job, jSkills);
        vo.setSkillScore(round2(skillCalc.score));
        vo.setMatchedRequiredSkills(skillCalc.matchedRequired);
        vo.setMissingRequiredSkills(skillCalc.missingRequired);
        vo.setMatchedPreferredSkills(skillCalc.matchedPreferred);
        vo.setMissingPreferredSkills(skillCalc.missingPreferred);
        List<String> allMatched = new ArrayList<>(skillCalc.matchedRequired);
        allMatched.addAll(skillCalc.matchedPreferred);
        List<String> allMissing = new ArrayList<>(skillCalc.missingRequired);
        allMissing.addAll(skillCalc.missingPreferred);
        vo.setMatchedSkills(allMatched);
        vo.setMissingSkills(allMissing);

        // Dim 1: Semantic Similarity (bge-m3 cosine stretched [0.40, 0.85] -> [0, 100], or degraded keyword score)
        float[] jVec = mockFailure ? null
                : (preParsedJobVec != null ? preParsedJobVec : JobProfileService.parseVector(job.getEmbeddingJson()));
        Double cos = (!mockFailure && bundle.getVector() != null && jVec != null)
                ? JobProfileService.cosineSimilarity(bundle.getVector(), jVec)
                : null;
        double semanticScore;
        boolean degraded = false;
        if (cos != null) {
            vo.setRawCosineSimilarity(round4(cos));
            semanticScore = clamp(((cos - 0.40) / 0.45) * 100.0, 0.0, 100.0);
        } else {
            degraded = true;
            vo.setRawCosineSimilarity(null);
            semanticScore = computeDegradedSemanticScore(bundle, job, jSkills, skillCalc.score);
        }
        vo.setSemanticScore(round2(semanticScore));
        vo.setDegraded(degraded);

        // Dim 3: Experience Relevance
        double expScore = computeExperienceDimension(bundle, job, jSkills);
        vo.setExperienceScore(round2(expScore));

        // Dim 4: Education Match
        double eduScore = computeEducationDimension(rDeg, jDeg);
        vo.setEducationScore(round2(eduScore));

        // Dim 5: City Match
        double cityScore = computeCityDimension(r.getExpectedCity(), r.getCurrentCity(), job.getCity());
        vo.setCityScore(round2(cityScore));

        // Dim 6: Salary Match
        double salaryScore = computeSalaryDimension(
                r.getExpectedSalaryMin(), r.getExpectedSalaryMax(),
                job.getSalaryMin(), job.getSalaryMax());
        vo.setSalaryScore(round2(salaryScore));

        double rawWeighted = weights.semantic * vo.getSemanticScore()
                + weights.skill * vo.getSkillScore()
                + weights.experience * vo.getExperienceScore()
                + weights.education * vo.getEducationScore()
                + weights.city * vo.getCityScore()
                + weights.salary * vo.getSalaryScore();
        double totalScore = round2(clamp(rawWeighted * penalty, 0.0, 100.0));
        vo.setTotalScore(totalScore);

        vo.setDimensions(List.of(
                dimMap("语义相似度", vo.getSemanticScore(), weights.semantic),
                dimMap("技能匹配", vo.getSkillScore(), weights.skill),
                dimMap("经历相关性", vo.getExperienceScore(), weights.experience),
                dimMap("学历匹配", vo.getEducationScore(), weights.education),
                dimMap("城市匹配", vo.getCityScore(), weights.city),
                dimMap("薪资匹配", vo.getSalaryScore(), weights.salary)
        ));

        vo.setRuleSummary(buildRuleSummary(vo, job));

        // Attach cached AI explanation if hashes still match and not in mock failure mode
        if (!mockFailure
                && existingCached != null
                && existingCached.getAiExplanation() != null && !existingCached.getAiExplanation().isBlank()
                && Objects.equals(existingCached.getResumeHash(), r.getContentHash())
                && Objects.equals(existingCached.getJobHash(), job.getContentHash())
                && (existingCached.getDegraded() == null || existingCached.getDegraded() == 0)) {
            vo.setAiExplanation(existingCached.getAiExplanation());
            vo.setAiModel(existingCached.getAiModel());
            vo.setAiExplanationCached(true);
        }

        return vo;
    }

    public ResumeBundle loadResumeBundle(Resume resume) {
        Long rid = resume.getId();
        return buildResumeBundle(
                resume,
                educationMapper.selectList(new LambdaQueryWrapper<ResumeEducation>().eq(ResumeEducation::getResumeId, rid)),
                experienceMapper.selectList(new LambdaQueryWrapper<ResumeExperience>().eq(ResumeExperience::getResumeId, rid)),
                projectMapper.selectList(new LambdaQueryWrapper<ResumeProject>().eq(ResumeProject::getResumeId, rid)),
                resumeSkillMapper.selectList(new LambdaQueryWrapper<ResumeSkill>().eq(ResumeSkill::getResumeId, rid))
        );
    }

    public ResumeBundle buildResumeBundle(
            Resume resume,
            List<ResumeEducation> edus,
            List<ResumeExperience> exps,
            List<ResumeProject> projs,
            List<ResumeSkill> skills) {
        ResumeBundle b = new ResumeBundle();
        b.setResume(resume);
        b.setEducations(edus == null ? List.of() : edus);
        b.setExperiences(exps == null ? List.of() : exps);
        b.setProjects(projs == null ? List.of() : projs);
        b.setSkills(skills == null ? List.of() : skills);
        b.setVector(JobProfileService.parseVector(resume.getEmbeddingJson()));

        // Precompute candidate normalized skill proficiency map once per resume (avoids N+1 DB lookups in hot ranking loop)
        Map<String, Double> candSkills = new HashMap<>();
        for (ResumeSkill rs : b.getSkills()) {
            if (rs.getNormalizedName() == null || rs.getNormalizedName().isBlank()) continue;
            String k = rs.getNormalizedName().trim().toLowerCase(Locale.ROOT);
            double pf = proficiencyFactor(rs.getProficiency());
            candSkills.merge(k, pf, Math::max);
        }
        String projStackText = b.getProjects().stream()
                .map(p -> (p.getTechStack() == null ? "" : p.getTechStack()) + " " + (p.getDescription() == null ? "" : p.getDescription()))
                .collect(Collectors.joining(" "));
        for (var ns : skillNormalizationService.extractFromText(projStackText)) {
            candSkills.putIfAbsent(ns.getNormalizedName().trim().toLowerCase(Locale.ROOT), 0.85);
        }
        b.setCandSkillProfMap(candSkills);

        String expAndProjTextRaw = nullToEmpty(resume.getExpectedPosition()) + " "
                + b.getExperiences().stream().map(e -> nullToEmpty(e.getJobTitle()) + " " + nullToEmpty(e.getDescription())).collect(Collectors.joining(" ")) + " "
                + b.getProjects().stream().map(p -> nullToEmpty(p.getProjectName()) + " " + nullToEmpty(p.getTechStack()) + " " + nullToEmpty(p.getDescription())).collect(Collectors.joining(" "));
        b.setExpAndProjTextLower(expAndProjTextRaw.toLowerCase(Locale.ROOT));
        Set<String> expSkills = new HashSet<>();
        for (var ns : skillNormalizationService.extractFromText(expAndProjTextRaw)) {
            if (ns.getNormalizedName() != null) {
                expSkills.add(ns.getNormalizedName().trim().toLowerCase(Locale.ROOT));
            }
        }
        b.setExpAndProjSkillsLower(expSkills);
        return b;
    }

    public WeightConfig loadNormalizedWeights() {
        WeightConfig cfg = new WeightConfig();
        List<SysConfig> list = sysConfigMapper.selectList(new LambdaQueryWrapper<SysConfig>()
                .likeRight(SysConfig::getConfigKey, "match.weight."));
        for (SysConfig sc : list) {
            double v = parsePositiveDouble(sc.getConfigValue(), -1);
            if (v < 0) continue;
            switch (sc.getConfigKey()) {
                case "match.weight.semantic" -> cfg.setSemantic(v);
                case "match.weight.skill" -> cfg.setSkill(v);
                case "match.weight.experience" -> cfg.setExperience(v);
                case "match.weight.education" -> cfg.setEducation(v);
                case "match.weight.city" -> cfg.setCity(v);
                case "match.weight.salary" -> cfg.setSalary(v);
                default -> {}
            }
        }
        double sum = cfg.semantic + cfg.skill + cfg.experience + cfg.education + cfg.city + cfg.salary;
        if (sum <= 1e-6) {
            return new WeightConfig();
        }
        cfg.setSemantic(cfg.semantic / sum);
        cfg.setSkill(cfg.skill / sum);
        cfg.setExperience(cfg.experience / sum);
        cfg.setEducation(cfg.education / sum);
        cfg.setCity(cfg.city / sum);
        cfg.setSalary(cfg.salary / sum);
        return cfg;
    }

    private static class SkillMatchCalc {
        double score;
        List<String> matchedRequired = new ArrayList<>();
        List<String> missingRequired = new ArrayList<>();
        List<String> matchedPreferred = new ArrayList<>();
        List<String> missingPreferred = new ArrayList<>();
    }

    private SkillMatchCalc computeSkillDimension(ResumeBundle bundle, Job job, List<JobSkill> jSkills) {
        SkillMatchCalc calc = new SkillMatchCalc();

        // Use precomputed candidate skill map from ResumeBundle (fallback compute if null)
        Map<String, Double> candSkills = bundle.getCandSkillProfMap();
        if (candSkills == null) {
            candSkills = new HashMap<>();
            for (ResumeSkill rs : bundle.getSkills()) {
                if (rs.getNormalizedName() == null || rs.getNormalizedName().isBlank()) continue;
                String k = rs.getNormalizedName().trim().toLowerCase(Locale.ROOT);
                candSkills.merge(k, proficiencyFactor(rs.getProficiency()), Math::max);
            }
        }

        List<JobSkill> reqList = new ArrayList<>();
        List<JobSkill> prefList = new ArrayList<>();
        for (JobSkill js : jSkills) {
            if ("REQUIRED".equalsIgnoreCase(js.getRequirementType())) {
                reqList.add(js);
            } else {
                prefList.add(js);
            }
        }

        if (reqList.isEmpty() && prefList.isEmpty()) {
            // Fallback: extract from JD requirements text
            for (var ns : skillNormalizationService.extractFromText(job.getTitle() + " " + job.getRequirements())) {
                JobSkill pseudo = new JobSkill();
                pseudo.setNormalizedName(ns.getNormalizedName());
                pseudo.setRequirementType("REQUIRED");
                pseudo.setWeight(ns.getWeight());
                reqList.add(pseudo);
            }
        }

        double reqScore = evaluateSkillBucket(reqList, candSkills, calc.matchedRequired, calc.missingRequired);
        double prefScore = evaluateSkillBucket(prefList, candSkills, calc.matchedPreferred, calc.missingPreferred);

        if (!reqList.isEmpty() && !prefList.isEmpty()) {
            calc.score = reqScore * 0.75 + prefScore * 0.25;
        } else if (!reqList.isEmpty()) {
            calc.score = reqScore;
        } else if (!prefList.isEmpty()) {
            calc.score = prefScore;
        } else {
            calc.score = 55.0;
        }
        return calc;
    }

    private double evaluateSkillBucket(
            List<JobSkill> bucket,
            Map<String, Double> candSkills,
            List<String> matchedOut,
            List<String> missingOut) {
        if (bucket.isEmpty()) return 0.0;
        double totalWeight = 0.0;
        double earnedWeight = 0.0;
        for (JobSkill js : bucket) {
            double w = js.getWeight() == null ? 1.0 : Math.max(0.5, js.getWeight().doubleValue());
            totalWeight += w;
            String key = js.getNormalizedName().trim().toLowerCase(Locale.ROOT);
            Double factor = candSkills.get(key);
            if (factor != null) {
                earnedWeight += w * factor;
                matchedOut.add(js.getNormalizedName());
            } else {
                missingOut.add(js.getNormalizedName());
            }
        }
        return totalWeight <= 0 ? 0.0 : clamp((earnedWeight / totalWeight) * 100.0, 0.0, 100.0);
    }

    private double proficiencyFactor(String prof) {
        if ("精通".equals(prof)) return 1.00;
        if ("熟练".equals(prof)) return 0.96;
        if ("熟悉".equals(prof)) return 0.90;
        if ("了解".equals(prof)) return 0.78;
        return 0.88;
    }

    /**
     * Deterministic fallback when bge-m3 embedding is disabled/unavailable:
     * combines keyword token Dice overlap (title/category/tags/projects/expectedPosition) with skill overlap.
     */
    private double computeDegradedSemanticScore(
            ResumeBundle bundle,
            Job job,
            List<JobSkill> jSkills,
            double skillScore) {
        Resume r = bundle.getResume();
        Set<String> resumeTokens = tokenize(
                nullToEmpty(r.getExpectedPosition()) + " "
                        + nullToEmpty(r.getProfileSummary()) + " "
                        + nullToEmpty(r.getSelfSummary()) + " "
                        + String.join(" ", JsonUtil.parseStringList(r.getSemanticTagsJson())) + " "
                        + bundle.getSkills().stream().map(ResumeSkill::getNormalizedName).collect(Collectors.joining(" ")) + " "
                        + bundle.getProjects().stream().map(p -> nullToEmpty(p.getProjectName()) + " " + nullToEmpty(p.getTechStack())).collect(Collectors.joining(" "))
        );
        Set<String> jobTokens = tokenize(
                nullToEmpty(job.getTitle()) + " "
                        + nullToEmpty(job.getCategory()) + " "
                        + String.join(" ", JsonUtil.parseStringList(job.getSemanticTagsJson())) + " "
                        + jSkills.stream().map(JobSkill::getNormalizedName).collect(Collectors.joining(" "))
        );

        double tokenOverlap = diceCoefficient(resumeTokens, jobTokens) * 100.0;
        return clamp(skillScore * 0.65 + tokenOverlap * 0.35, 10.0, 96.0);
    }

    private double computeExperienceDimension(ResumeBundle bundle, Job job, List<JobSkill> jSkills) {
        Resume r = bundle.getResume();
        double rExp = r.getTotalExpYears() == null ? 0.0 : r.getTotalExpYears().doubleValue();
        int jExpMin = job.getExpMinYears() == null ? 0 : job.getExpMinYears();

        // Part A (50%): Experience years & practical exposure
        double yearsPart;
        if (jExpMin <= 0) {
            // Campus / Intern job: having internships or projects strongly boosts readiness
            int pracCount = bundle.getExperiences().size() * 2 + bundle.getProjects().size();
            yearsPart = clamp(58.0 + pracCount * 9.0 + Math.min(rExp, 2.0) * 10.0, 50.0, 100.0);
        } else if (rExp >= jExpMin) {
            yearsPart = 96.0;
        } else {
            yearsPart = clamp((rExp / jExpMin) * 78.0 + (bundle.getProjects().isEmpty() ? 0 : 8.0), 20.0, 82.0);
        }

        // Part B (50%): Project & internship stack + target role alignment with job
        final String expAndProjText = bundle.getExpAndProjTextLower() != null
                ? bundle.getExpAndProjTextLower()
                : (nullToEmpty(r.getExpectedPosition()) + " "
                + bundle.getExperiences().stream().map(e -> nullToEmpty(e.getJobTitle()) + " " + nullToEmpty(e.getDescription())).collect(Collectors.joining(" ")) + " "
                + bundle.getProjects().stream().map(p -> nullToEmpty(p.getProjectName()) + " " + nullToEmpty(p.getTechStack()) + " " + nullToEmpty(p.getDescription())).collect(Collectors.joining(" ")))
                .toLowerCase(Locale.ROOT);

        double relevancePart;
        if (jSkills.isEmpty()) {
            relevancePart = 65.0;
        } else {
            Set<String> extractedExpSkills = bundle.getExpAndProjSkillsLower();
            long hitInProjects = jSkills.stream()
                    .filter(js -> matchesSkillInExperienceText(expAndProjText, extractedExpSkills, js.getNormalizedName()))
                    .count();
            double stackRatio = (double) hitInProjects / jSkills.size();
            // Role / category bonus
            double roleBonus = 0.0;
            String pos = nullToEmpty(r.getExpectedPosition()).toLowerCase(Locale.ROOT);
            String title = nullToEmpty(job.getTitle()).toLowerCase(Locale.ROOT);
            String cat = nullToEmpty(job.getCategory()).toLowerCase(Locale.ROOT);
            if (!pos.isEmpty() && (title.contains(pos) || pos.contains(cat) || diceCoefficient(tokenize(pos), tokenize(title + " " + cat)) >= 0.28)) {
                roleBonus = 18.0;
            }
            relevancePart = clamp(stackRatio * 82.0 + roleBonus + 10.0, 15.0, 100.0);
        }

        return clamp(yearsPart * 0.50 + relevancePart * 0.50, 0.0, 100.0);
    }

    private boolean matchesSkillInExperienceText(String expTextLower, Set<String> extractedSkillsLower, String normalizedSkill) {
        if (normalizedSkill == null || normalizedSkill.isBlank()) return false;
        String sk = normalizedSkill.trim().toLowerCase(Locale.ROOT);
        if (extractedSkillsLower != null && extractedSkillsLower.contains(sk)) {
            return true;
        }
        if (expTextLower == null || expTextLower.isBlank()) return false;
        // Strict word-boundary match for ASCII skills prevents "Java" matching "JavaScript" or "C" matching every word
        if (sk.matches("^[a-z0-9.+#/\\-\\s]+$")) {
            return java.util.regex.Pattern.compile("(?<![a-z0-9+#])" + java.util.regex.Pattern.quote(sk) + "(?![a-z0-9+#])")
                    .matcher(expTextLower).find();
        }
        return expTextLower.contains(sk);
    }

    private double computeEducationDimension(int resumeDeg, int jobDeg) {
        if (resumeDeg > jobDeg) return 100.0;
        if (resumeDeg == jobDeg) return 95.0;
        int gap = jobDeg - resumeDeg;
        return gap == 1 ? 50.0 : 20.0;
    }

    private double computeCityDimension(String expectedCity, String currentCity, String jobCity) {
        String jc = cleanCity(jobCity);
        String ec = cleanCity(expectedCity);
        String cc = cleanCity(currentCity);
        if (jc.isEmpty()) return 80.0;
        if (jc.contains("远程") || jc.equalsIgnoreCase("remote") || jc.contains("不限")) return 92.0;
        if (!ec.isEmpty() && jc.equals(ec)) return 100.0;
        if (!cc.isEmpty() && jc.equals(cc)) return 86.0;
        for (Set<String> cluster : CITY_CLUSTERS) {
            if (cluster.contains(jc) && ((!ec.isEmpty() && cluster.contains(ec)) || (!cc.isEmpty() && cluster.contains(cc)))) {
                return 78.0;
            }
        }
        return 45.0;
    }

    private double computeSalaryDimension(Integer expMin, Integer expMax, Integer jobMin, Integer jobMax) {
        int eMin = expMin == null || expMin <= 0 ? 8 : expMin;
        int eMax = expMax == null || expMax < eMin ? eMin + 5 : expMax;
        int jMin = jobMin == null || jobMin <= 0 ? 8 : jobMin;
        int jMax = jobMax == null || jobMax < jMin ? jMin + 5 : jobMax;

        // Job pays higher than or covers expectation, with mild decay for extreme seniority mismatch
        if (jMin >= eMin) {
            if (jMin > eMax * 2.5) return 58.0;
            if (jMin > eMax * 1.8) return 80.0;
            return 100.0;
        }
        int overlapStart = Math.max(eMin, jMin);
        int overlapEnd = Math.min(eMax, jMax);
        if (overlapEnd >= overlapStart) {
            double overlapRatio = (double) (overlapEnd - overlapStart + 1) / Math.max(1, (eMax - eMin + 1));
            return clamp(76.0 + overlapRatio * 24.0, 76.0, 100.0);
        }
        // Job max is below expected min
        double ratio = (double) jMax / Math.max(1, eMin);
        return clamp(ratio * 82.0, 20.0, 74.0);
    }

    private String buildRuleSummary(MatchItemVO vo, Job job) {
        StringBuilder sb = new StringBuilder();
        String grade = vo.getTotalScore() >= 82 ? "高度匹配"
                : (vo.getTotalScore() >= 68 ? "较为匹配" : (vo.getTotalScore() >= 52 ? "潜在匹配" : "匹配度偏低"));
        sb.append(String.format("综合评估【%s（%.1f分）】。", grade, vo.getTotalScore()));

        if (!vo.getMatchedRequiredSkills().isEmpty()) {
            sb.append("命中核心必需技能 ")
              .append(String.join("、", vo.getMatchedRequiredSkills().stream().limit(5).toList()))
              .append("；");
        } else if (!vo.getMatchedSkills().isEmpty()) {
            sb.append("命中技能 ")
              .append(String.join("、", vo.getMatchedSkills().stream().limit(4).toList()))
              .append("；");
        }
        if (!vo.getMissingRequiredSkills().isEmpty()) {
            sb.append("待补齐必需技能：")
              .append(String.join("、", vo.getMissingRequiredSkills().stream().limit(4).toList()))
              .append("。");
        } else if (!vo.getMissingPreferredSkills().isEmpty()) {
            sb.append("必需技能已全部覆盖，可进一步补充加分项：")
              .append(String.join("、", vo.getMissingPreferredSkills().stream().limit(3).toList()))
              .append("。");
        } else {
            sb.append("岗位要求技能覆盖全面。");
        }
        if (!vo.getConstraintWarnings().isEmpty()) {
            sb.append("注意：").append(String.join("；", vo.getConstraintWarnings())).append("。");
        }
        if (vo.isDegraded()) {
            sb.append("（当前使用规则+词典降级评分模式）");
        }
        return sb.toString();
    }

    private String buildGroundedExplainPrompt(ResumeBundle bundle, Job job, MatchItemVO item) {
        Resume r = bundle.getResume();
        String eduText = bundle.getEducations().stream()
                .map(e -> e.getSchoolName() + " " + e.getMajor() + " " + e.getDegreeName() + " " + nullToEmpty(e.getGpaOrRank()))
                .collect(Collectors.joining("；"));
        String expText = bundle.getExperiences().stream()
                .map(e -> e.getCompanyName() + "-" + e.getJobTitle() + "：" + nullToEmpty(e.getDescription()))
                .collect(Collectors.joining("\n"));
        String projText = bundle.getProjects().stream()
                .map(p -> p.getProjectName() + "（技术栈：" + nullToEmpty(p.getTechStack()) + "）：" + nullToEmpty(p.getDescription()) + " 成果：" + nullToEmpty(p.getAchievements()))
                .collect(Collectors.joining("\n"));
        String skillText = bundle.getSkills().stream()
                .map(s -> s.getNormalizedName() + "(" + s.getProficiency() + ")")
                .collect(Collectors.joining("、"));

        return String.format("""
                你是严谨的高校招聘与人岗匹配分析专家。请严格基于下面给出的真实简历片段、目标岗位 JD 以及后端已经计算完成的六维得分与差距数据，输出一份结构清晰、可追溯的中文匹配原因分析（纯文本分点，300~450字）。

                【严格防幻觉约束】
                1. 只能引用下面提供的真实经历、技能与得分，绝对禁止编造简历中未出现的公司、项目、技能或数据。
                2. 请严格分为三个小节输出：
                   【一、核心匹配优势】引用具体命中的技能和项目/实习证据，说明为什么适合该岗位；
                   【二、主要差距与风险】明确指出缺失的必需/加分技能、学历或年限约束风险；
                   【三、投递与面试建议】给出 2~3 条贴合该岗位的具体准备方向。

                === 后端六维匹配计算结果 ===
                综合匹配分：%.1f / 100（软硬约束惩罚系数：%.2f）
                分项得分：语义相似度 %.1f%s | 技能匹配 %.1f | 经历相关性 %.1f | 学历匹配 %.1f | 城市匹配 %.1f | 薪资匹配 %.1f
                命中必需技能：%s
                缺失必需技能：%s
                命中加分技能：%s
                缺失加分技能：%s
                约束预警：%s

                === 候选人真实简历片段 ===
                姓名：%s | 学历：%s | 经验：%.1f年 | 意向：%s（%s，%d-%dK）
                教育：%s
                技能：%s
                实习/工作：
                %s
                项目经历：
                %s

                === 目标岗位 JD ===
                岗位：%s（%s，%s，%d-%dK，要求%s/%s）
                职责：%s
                要求：%s
                """,
                item.getTotalScore(), item.getConstraintPenalty(),
                item.getSemanticScore(),
                item.getRawCosineSimilarity() != null ? String.format("(余弦=%.3f)", item.getRawCosineSimilarity()) : "(规则降级)",
                item.getSkillScore(), item.getExperienceScore(), item.getEducationScore(), item.getCityScore(), item.getSalaryScore(),
                String.join("、", item.getMatchedRequiredSkills()),
                String.join("、", item.getMissingRequiredSkills()),
                String.join("、", item.getMatchedPreferredSkills()),
                String.join("、", item.getMissingPreferredSkills()),
                item.getConstraintWarnings().isEmpty() ? "无" : String.join("；", item.getConstraintWarnings()),
                nullToEmpty(r.getCandidateName()), nullToEmpty(r.getHighestDegreeName()),
                r.getTotalExpYears() == null ? 0.0 : r.getTotalExpYears().doubleValue(),
                nullToEmpty(r.getExpectedPosition()), nullToEmpty(r.getExpectedCity()),
                r.getExpectedSalaryMin() == null ? 0 : r.getExpectedSalaryMin(),
                r.getExpectedSalaryMax() == null ? 0 : r.getExpectedSalaryMax(),
                eduText.isEmpty() ? "未填写" : eduText,
                skillText.isEmpty() ? "未填写" : skillText,
                expText.isEmpty() ? "无" : expText,
                projText.isEmpty() ? "无" : projText,
                nullToEmpty(job.getTitle()), nullToEmpty(job.getCategory()), nullToEmpty(job.getCity()),
                job.getSalaryMin(), job.getSalaryMax(), nullToEmpty(job.getDegreeName()), nullToEmpty(job.getExpLabel()),
                nullToEmpty(job.getDescription()), nullToEmpty(job.getRequirements())
        );
    }

    private String buildTemplateExplanation(ResumeBundle bundle, Job job, MatchItemVO item, boolean mockFailure) {
        String modeNote = mockFailure
                ? "【降级说明】系统当前处于 AI 故障降级演示模式，以下分析由后端六维规则引擎基于真实简历证据生成。\n\n"
                : "【降级说明】大模型服务暂不可用，以下分析由后端六维规则引擎自动生成。\n\n";
        String projNames = bundle.getProjects().stream().map(ResumeProject::getProjectName).limit(2).collect(Collectors.joining("、"));
        return modeNote
                + "【一、核心匹配优势】\n"
                + String.format("1. 综合得分 %.1f 分（技能匹配 %.1f 分、经历相关性 %.1f 分、学历匹配 %.1f 分）。\n",
                item.getTotalScore(), item.getSkillScore(), item.getExperienceScore(), item.getEducationScore())
                + "2. 已命中岗位技能：" + (item.getMatchedSkills().isEmpty() ? "暂无直接词典命中" : String.join("、", item.getMatchedSkills())) + "。\n"
                + (projNames.isEmpty() ? "" : "3. 现有项目经历（" + projNames + "）与目标岗位方向存在可迁移经验。\n")
                + "\n【二、主要差距与风险】\n"
                + "1. 缺失核心必需技能：" + (item.getMissingRequiredSkills().isEmpty() ? "无明显缺失，核心技能覆盖良好" : String.join("、", item.getMissingRequiredSkills())) + "。\n"
                + "2. 缺失加分技能：" + (item.getMissingPreferredSkills().isEmpty() ? "无" : String.join("、", item.getMissingPreferredSkills())) + "。\n"
                + (item.getConstraintWarnings().isEmpty() ? "3. 学历与年限条件均满足岗位要求。\n"
                : "3. 约束预警：" + String.join("；", item.getConstraintWarnings()) + "。\n")
                + "\n【三、投递与面试建议】\n"
                + "1. 投递前建议点击「简历完善建议」，围绕岗位 JD 关键词强化已有项目的量化成果与技术细节。\n"
                + "2. 面试重点梳理已命中核心技能的底层原理，并对缺失项提前准备基础概念与学习规划。";
    }

    private void upsertMatchResult(MatchItemVO item, String resumeHash, String jobHash, MatchResult existing) {
        String rHash = nullToEmpty(resumeHash);
        String jHash = nullToEmpty(jobHash);
        boolean hasNewAiExplain = item.getAiExplanation() != null && !item.getAiExplanation().isBlank()
                && !item.isAiExplanationCached();
        if (existing != null
                && !hasNewAiExplain
                && Objects.equals(existing.getResumeHash(), rHash)
                && Objects.equals(existing.getJobHash(), jHash)
                && existing.getTotalScore() != null
                && Math.abs(existing.getTotalScore().doubleValue() - item.getTotalScore()) < 0.01
                && Objects.equals(existing.getDegraded(), item.isDegraded() ? 1 : 0)) {
            // Skip redundant DB UPDATE on read path when persisted snapshot is already identical
            return;
        }

        MatchResult mr = existing != null ? existing : new MatchResult();
        mr.setResumeId(item.getResumeId());
        mr.setJobId(item.getJobId());
        mr.setResumeHash(rHash);
        mr.setJobHash(jHash);
        mr.setTotalScore(BigDecimal.valueOf(item.getTotalScore()));
        mr.setSemanticScore(BigDecimal.valueOf(item.getSemanticScore()));
        mr.setSkillScore(BigDecimal.valueOf(item.getSkillScore()));
        mr.setExperienceScore(BigDecimal.valueOf(item.getExperienceScore()));
        mr.setEducationScore(BigDecimal.valueOf(item.getEducationScore()));
        mr.setCityScore(BigDecimal.valueOf(item.getCityScore()));
        mr.setSalaryScore(BigDecimal.valueOf(item.getSalaryScore()));
        mr.setConstraintPenalty(BigDecimal.valueOf(item.getConstraintPenalty()));
        mr.setConstraintWarningsJson(JsonUtil.toJson(item.getConstraintWarnings()));
        mr.setMatchedSkillsJson(JsonUtil.toJson(item.getMatchedSkills()));
        mr.setMissingSkillsJson(JsonUtil.toJson(item.getMissingSkills()));
        mr.setRuleSummary(item.getRuleSummary());
        if (item.getAiExplanation() != null && !item.getAiExplanation().isBlank()) {
            mr.setAiExplanation(item.getAiExplanation());
            mr.setAiModel(nullToEmpty(item.getAiModel()));
        }
        mr.setDegraded(item.isDegraded() ? 1 : 0);

        if (mr.getId() == null) {
            try {
                matchResultMapper.insert(mr);
            } catch (Exception e) {
                // Handle concurrent unique key race
                MatchResult again = matchResultMapper.selectOne(new LambdaQueryWrapper<MatchResult>()
                        .eq(MatchResult::getResumeId, item.getResumeId())
                        .eq(MatchResult::getJobId, item.getJobId()));
                if (again != null) {
                    mr.setId(again.getId());
                    matchResultMapper.updateById(mr);
                }
            }
        } else {
            matchResultMapper.updateById(mr);
        }
    }

    private Resume resolveStudentResume(Long resumeId, CurrentUser user) {
        if (resumeId != null) {
            return resumeMapper.selectById(resumeId);
        }
        List<Resume> list = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                .eq(Resume::getUserId, user.getUserId())
                .orderByDesc(Resume::getIsDefault)
                .orderByDesc(Resume::getUpdatedAt));
        if (!list.isEmpty()) return list.get(0);
        // Admin preview convenience: fall back to first public resume
        if ("ADMIN".equals(user.getRole())) {
            List<Resume> any = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                    .orderByAsc(Resume::getId).last("LIMIT 1"));
            return any.isEmpty() ? null : any.get(0);
        }
        return null;
    }

    public void assertCanAccessResume(Resume r, CurrentUser user) {
        if ("ADMIN".equals(user.getRole())) return;
        if (Objects.equals(r.getUserId(), user.getUserId())) return;
        if ("HR".equals(user.getRole()) && r.getIsPublic() != null && r.getIsPublic() == 1) return;
        throw new BusinessException(403, "无权访问该简历的匹配信息");
    }

    private String buildRecCacheKey(
            Long resumeId, String resumeHash, String weightSig,
            boolean mockFailure, boolean onlyQualified,
            String city, String jobType, String categoryGroup, String category, int topN) {
        String catalogVer = jobProfileService.getCatalogVersion();
        String resumeVer = jobProfileService.getResumeCacheVersion(resumeId);
        String raw = String.join("|",
                catalogVer, resumeVer,
                nullToEmpty(resumeHash), weightSig, String.valueOf(mockFailure),
                String.valueOf(onlyQualified), city, jobType, categoryGroup, category, String.valueOf(topN));
        return JobProfileService.MATCH_REC_CACHE_PREFIX + resumeId + ":" + JsonUtil.sha256(raw).substring(0, 16);
    }

    private String normalizeFilter(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.isEmpty() || "全部".equals(t) || "ALL".equalsIgnoreCase(t)) return "";
        return t;
    }

    private String cleanCity(String c) {
        if (c == null) return "";
        return c.trim().replace("市", "");
    }

    private Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) return Collections.emptySet();
        String lower = text.toLowerCase(Locale.ROOT);
        Set<String> tokens = new HashSet<>();
        for (String part : lower.split("[\\s,，、/|()（）\\[\\]【】;；:：.。!！?？\\-]+")) {
            if (part.length() >= 2) {
                tokens.add(part);
                // Extract CJK bigrams so unsegmented Chinese phrases match accurately in degraded mode
                StringBuilder cjkRun = new StringBuilder();
                for (int i = 0; i < part.length(); i++) {
                    char ch = part.charAt(i);
                    if (ch >= 0x4E00 && ch <= 0x9FFF) {
                        cjkRun.append(ch);
                    } else {
                        addCjkBigrams(cjkRun, tokens);
                        cjkRun.setLength(0);
                    }
                }
                addCjkBigrams(cjkRun, tokens);
            }
        }
        return tokens;
    }

    private void addCjkBigrams(StringBuilder cjkRun, Set<String> tokens) {
        if (cjkRun.length() < 2) return;
        for (int i = 0; i < cjkRun.length() - 1; i++) {
            tokens.add(cjkRun.substring(i, i + 2));
        }
    }

    private double diceCoefficient(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        long inter = a.stream().filter(b::contains).count();
        return (2.0 * inter) / (a.size() + b.size());
    }

    private Map<String, Object> dimMap(String name, double score, double weight) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("score", score);
        m.put("weight", round4(weight));
        return m;
    }

    private double parsePositiveDouble(String val, double def) {
        try {
            double d = Double.parseDouble(val.trim());
            return (Double.isFinite(d) && d >= 0 && d <= 10.0) ? d : def;
        } catch (Exception e) {
            return def;
        }
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double round2(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static double round4(double v) {
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
