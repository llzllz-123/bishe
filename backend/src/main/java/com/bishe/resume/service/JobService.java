package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.JdParseResponseVO;
import com.bishe.resume.dto.JobDetailVO;
import com.bishe.resume.dto.JobSaveRequest;
import com.bishe.resume.entity.Company;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.JobApplication;
import com.bishe.resume.entity.JobSkill;
import com.bishe.resume.entity.Resume;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.entity.UserJobBehavior;
import com.bishe.resume.mapper.CompanyMapper;
import com.bishe.resume.mapper.JobApplicationMapper;
import com.bishe.resume.mapper.JobMapper;
import com.bishe.resume.mapper.JobSkillMapper;
import com.bishe.resume.mapper.ResumeMapper;
import com.bishe.resume.mapper.SysUserMapper;
import com.bishe.resume.mapper.UserJobBehaviorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobService {
    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final CompanyMapper companyMapper;
    private final SysUserMapper sysUserMapper;
    private final UserJobBehaviorMapper behaviorMapper;
    private final JobApplicationMapper jobApplicationMapper;
    private final ResumeMapper resumeMapper;
    private final SkillNormalizationService skillNormalizationService;
    private final JobProfileService jobProfileService;
    private final AiGatewayService aiGatewayService;
    private final JobCategoryService jobCategoryService;

    public Map<String, Object> searchJobs(
            String keyword, String city, String categoryGroup, String category, String jobType,
            String sourcePlatform, Integer degreeLevel, Integer salaryMin, Integer page, Integer size,
            CurrentUser currentUser) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 || size > 100 ? 12 : size;

        LambdaQueryWrapper<Job> qw = new LambdaQueryWrapper<>();
        qw.eq(Job::getStatus, "PUBLISHED");
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            if (kw.matches("^[A-Za-z0-9+#._\\-]+$")) {
                // Strict word-boundary match for ASCII tech keywords (prevents "Java" matching "JavaScript")
                String escaped = kw.toLowerCase(Locale.ROOT).replaceAll("([.+#?*^$()\\[\\]{}|\\\\])", "\\\\$1");
                String regex = "(^|[^a-z0-9])" + escaped + "([^a-z0-9]|$)";
                String kwLower = kw.toLowerCase(Locale.ROOT);
                qw.and(w -> w.apply("LOWER(title) REGEXP {0}", regex)
                        .or().apply("LOWER(category) REGEXP {0}", regex)
                        .or().apply("LOWER(requirements) REGEXP {0}", regex)
                        .or().apply("LOWER(description) REGEXP {0}", regex)
                        .or().apply("EXISTS (SELECT 1 FROM job_skill js WHERE js.job_id = job.id AND LOWER(js.normalized_name) = {0})", kwLower));
            } else {
                String kwLower = kw.toLowerCase(Locale.ROOT);
                qw.and(w -> w.like(Job::getTitle, kw)
                        .or().like(Job::getCategoryGroup, kw)
                        .or().like(Job::getCategory, kw)
                        .or().like(Job::getRequirements, kw)
                        .or().apply("EXISTS (SELECT 1 FROM job_skill js WHERE js.job_id = job.id AND LOWER(js.normalized_name) = {0})", kwLower));
            }
        }
        if (city != null && !city.isBlank() && !"全部".equals(city)) {
            qw.eq(Job::getCity, city.trim());
        }
        if (categoryGroup != null && !categoryGroup.isBlank() && !"全部".equals(categoryGroup)) {
            qw.eq(Job::getCategoryGroup, categoryGroup.trim());
        }
        if (category != null && !category.isBlank() && !"全部".equals(category)) {
            qw.eq(Job::getCategory, category.trim());
        }
        if (jobType != null && !jobType.isBlank() && !"ALL".equalsIgnoreCase(jobType)) {
            qw.eq(Job::getJobType, jobType.trim().toUpperCase(Locale.ROOT));
        }
        if (sourcePlatform != null && !sourcePlatform.isBlank() && !"ALL".equalsIgnoreCase(sourcePlatform)) {
            if ("ONLINE".equalsIgnoreCase(sourcePlatform)) {
                qw.ne(Job::getSourcePlatform, "LOCAL");
            } else {
                qw.eq(Job::getSourcePlatform, sourcePlatform.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (degreeLevel != null && degreeLevel > 0) {
            qw.le(Job::getDegreeLevel, degreeLevel);
        }
        if (salaryMin != null && salaryMin > 0) {
            qw.ge(Job::getSalaryMax, salaryMin);
        }
        qw.orderByDesc(Job::getPublishedAt).orderByDesc(Job::getId);

        Page<Job> result = jobMapper.selectPage(new Page<>(p, s), qw);
        List<JobDetailVO> records = enrichJobs(result.getRecords(), currentUser);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("records", records);
        resp.put("total", result.getTotal());
        resp.put("page", p);
        resp.put("size", s);
        return resp;
    }

    public JobDetailVO getDetail(Long jobId, CurrentUser currentUser) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BusinessException(404, "岗位不存在");
        }
        boolean published = "PUBLISHED".equals(job.getStatus());
        if (!published) {
            boolean allowed = currentUser != null && (
                    "ADMIN".equals(currentUser.getRole())
                            || Objects.equals(job.getHrUserId(), currentUser.getUserId())
            );
            if (!allowed) {
                throw new BusinessException(404, "岗位不存在或暂未发布");
            }
        }
        if (published) {
            jobMapper.incrementViewCount(jobId);
            job.setViewCount((job.getViewCount() == null ? 0 : job.getViewCount()) + 1);
            if (currentUser != null && "STUDENT".equals(currentUser.getRole())) {
                recordBehavior(currentUser.getUserId(), jobId, "VIEW");
            }
        }
        return enrichJobs(List.of(job), currentUser).get(0);
    }

    public List<JobDetailVO> listMyHrJobs(CurrentUser hr) {
        List<Job> jobs = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .eq(Job::getHrUserId, hr.getUserId())
                .orderByDesc(Job::getUpdatedAt));
        return enrichJobs(jobs, hr);
    }

    public JdParseResponseVO parseJd(String rawText) {
        JdParseResponseVO res = aiGatewayService.parseJobDescription(rawText);
        if (res != null && res.getDraft() != null) {
            String[] pair = jobCategoryService.resolveCategoryPair(
                    res.getDraft().getCategoryGroup(), res.getDraft().getCategory(),
                    res.getDraft().getTitle() + " " + rawText);
            res.getDraft().setCategoryGroup(pair[0]);
            res.getDraft().setCategory(pair[1]);
        }
        return res;
    }

    @Transactional
    public JobDetailVO saveJob(Long id, JobSaveRequest req, CurrentUser hr) {
        if (!"HR".equals(hr.getRole()) && !"ADMIN".equals(hr.getRole())) {
            throw new BusinessException(403, "仅企业HR或管理员可发布岗位");
        }
        SysUser hrUser = sysUserMapper.selectById(hr.getUserId());
        Long companyId = hrUser != null && hrUser.getCompanyId() != null ? hrUser.getCompanyId() : 1L;

        Job job;
        if (id == null) {
            job = new Job();
            job.setCompanyId(companyId);
            job.setHrUserId(hr.getUserId());
            job.setStatus("ADMIN".equals(hr.getRole()) ? "PUBLISHED" : "PENDING_REVIEW");
            job.setSourcePlatform("LOCAL");
            job.setExternalId("");
            job.setSourceUrl("");
            job.setViewCount(0);
            job.setApplyCount(0);
            if ("ADMIN".equals(hr.getRole())) {
                job.setPublishedAt(LocalDateTime.now());
            }
        } else {
            job = jobMapper.selectById(id);
            if (job == null) throw new BusinessException(404, "岗位不存在");
            if (!"ADMIN".equals(hr.getRole()) && !Objects.equals(job.getHrUserId(), hr.getUserId())) {
                throw new BusinessException(403, "无权修改其他HR发布的岗位");
            }
            if (!"ADMIN".equals(hr.getRole()) && "REJECTED".equals(job.getStatus())) {
                job.setStatus("PENDING_REVIEW");
                job.setRejectReason("");
            }
        }

        job.setTitle(req.getTitle().trim());
        job.setJobType(req.getJobType().trim().toUpperCase(Locale.ROOT));
        String[] resolvedCat = jobCategoryService.resolveCategoryPair(
                req.getCategoryGroup(), req.getCategory(), req.getTitle() + " " + req.getDescription());
        job.setCategoryGroup(resolvedCat[0]);
        job.setCategory(req.getCategory() != null && !req.getCategory().isBlank() ? req.getCategory().trim() : resolvedCat[1]);
        job.setCity(req.getCity().trim());
        job.setDistrict(req.getDistrict() == null ? "" : req.getDistrict().trim());
        job.setAddress(req.getAddress() == null ? "" : req.getAddress().trim());
        job.setSalaryMin(req.getSalaryMin());
        job.setSalaryMax(Math.max(req.getSalaryMin(), req.getSalaryMax()));
        job.setSalaryMonths(req.getSalaryMonths() == null ? 13 : req.getSalaryMonths());
        job.setDegreeLevel(req.getDegreeLevel() == null ? 2 : req.getDegreeLevel());
        job.setDegreeName(degreeLevelToName(job.getDegreeLevel()));
        job.setExpMinYears(req.getExpMinYears() == null ? 0 : req.getExpMinYears());
        job.setExpMaxYears(req.getExpMaxYears() == null ? 2 : req.getExpMaxYears());
        job.setExpLabel(req.getExpLabel() == null || req.getExpLabel().isBlank()
                ? (job.getExpMinYears() == 0 ? "应届生/校招" : job.getExpMinYears() + "-" + job.getExpMaxYears() + "年")
                : req.getExpLabel().trim());
        job.setWelfareTagsJson(JsonUtil.toJson(req.getWelfareTags()));
        if (req.getSemanticTags() != null && !req.getSemanticTags().isEmpty()) {
            job.setSemanticTagsJson(JsonUtil.toJson(req.getSemanticTags()));
        }
        job.setDescription(req.getDescription().trim());
        job.setRequirements(req.getRequirements().trim());
        job.setContentHash(JsonUtil.sha256(job.getTitle() + "|" + job.getDescription() + "|" + job.getRequirements()));

        if (id == null) {
            jobMapper.insert(job);
        } else {
            jobMapper.updateById(job);
            jobSkillMapper.delete(new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, id));
        }

        Set<String> seen = new HashSet<>();
        List<String> reqSkills = req.getRequiredSkills() == null ? List.of() : req.getRequiredSkills();
        List<String> prefSkills = req.getPreferredSkills() == null ? List.of() : req.getPreferredSkills();

        // If HR left skills empty, auto-extract from JD text via dictionary
        if (reqSkills.isEmpty() && prefSkills.isEmpty()) {
            var extracted = skillNormalizationService.extractFromText(job.getTitle() + "\n" + job.getRequirements());
            for (var ns : extracted) {
                if (seen.add(ns.getNormalizedName())) {
                    JobSkill js = new JobSkill();
                    js.setJobId(job.getId());
                    js.setSkillId(ns.getSkillId());
                    js.setRawName(ns.getRawName());
                    js.setNormalizedName(ns.getNormalizedName());
                    js.setRequirementType("REQUIRED");
                    js.setWeight(ns.getWeight());
                    jobSkillMapper.insert(js);
                }
            }
        } else {
            insertJobSkills(job.getId(), reqSkills, "REQUIRED", seen);
            insertJobSkills(job.getId(), prefSkills, "PREFERRED", seen);
        }

        // Run external Ollama embedding rebuild AFTER DB transaction commits so DB connections are never held during HTTP calls
        final Long savedJobId = job.getId();
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        jobProfileService.rebuildJobEmbedding(savedJobId);
                    } catch (Exception e) {
                        log.warn("Post-commit rebuildJobEmbedding failed for job {}: {}", savedJobId, e.getMessage());
                        jobProfileService.evictAllMatchCaches();
                    }
                }
            });
        } else {
            jobProfileService.rebuildJobEmbedding(savedJobId);
        }
        Job refreshed = jobMapper.selectById(savedJobId);
        return enrichJobs(List.of(refreshed != null ? refreshed : job), hr).get(0);
    }

    public void updateJobStatus(Long jobId, String status, CurrentUser hr) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "岗位不存在");
        boolean isAdmin = "ADMIN".equals(hr.getRole());
        if (!isAdmin && !Objects.equals(job.getHrUserId(), hr.getUserId())) {
            throw new BusinessException(403, "无权操作该岗位");
        }
        if (status == null || status.isBlank()) {
            throw new BusinessException(400, "状态不能为空");
        }
        String target = status.trim().toUpperCase(Locale.ROOT);
        if (!List.of("PUBLISHED", "OFFLINE", "PENDING_REVIEW").contains(target)) {
            throw new BusinessException(400, "非法状态");
        }
        String current = job.getStatus() == null ? "" : job.getStatus().toUpperCase(Locale.ROOT);
        if (!isAdmin) {
            if ("PUBLISHED".equals(target)) {
                if ("PENDING_REVIEW".equals(current) || "REJECTED".equals(current)) {
                    throw new BusinessException(403, "岗位尚未通过平台审核，无法直接上架");
                }
                if ("OFFLINE".equals(current)
                        && (job.getPublishedAt() == null
                        || (job.getRejectReason() != null && !job.getRejectReason().isBlank()))) {
                    throw new BusinessException(403, "该岗位尚未通过平台审核，请重新提交审核");
                }
            }
            if ("PENDING_REVIEW".equals(target)) {
                job.setRejectReason("");
            }
        }
        job.setStatus(target);
        if ("PUBLISHED".equals(target)) {
            job.setPublishedAt(LocalDateTime.now());
            job.setRejectReason("");
        }
        jobMapper.updateById(job);
        jobProfileService.evictAllMatchCaches();
    }

    public boolean toggleBehavior(Long userId, Long jobId, String action) {
        String act = action.trim().toUpperCase(Locale.ROOT);
        if (!List.of("FAVORITE", "DISLIKE").contains(act)) {
            throw new BusinessException(400, "不支持的行为类型");
        }
        LambdaQueryWrapper<UserJobBehavior> qw = new LambdaQueryWrapper<UserJobBehavior>()
                .eq(UserJobBehavior::getUserId, userId)
                .eq(UserJobBehavior::getJobId, jobId)
                .eq(UserJobBehavior::getAction, act);
        UserJobBehavior existing = behaviorMapper.selectOne(qw);
        if (existing != null) {
            behaviorMapper.deleteById(existing.getId());
            if ("DISLIKE".equals(act)) evictUserResumeCaches(userId);
            return false;
        }
        UserJobBehavior b = new UserJobBehavior();
        b.setUserId(userId);
        b.setJobId(jobId);
        b.setAction(act);
        behaviorMapper.insert(b);
        if ("DISLIKE".equals(act)) evictUserResumeCaches(userId);
        return true;
    }

    private void evictUserResumeCaches(Long userId) {
        List<Resume> resumes = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                .select(Resume::getId)
                .eq(Resume::getUserId, userId));
        for (Resume r : resumes) {
            jobProfileService.evictResumeMatchCaches(r.getId());
        }
    }

    public List<JobDetailVO> listDislikedJobs(CurrentUser user) {
        List<UserJobBehavior> behaviors = behaviorMapper.selectList(new LambdaQueryWrapper<UserJobBehavior>()
                .eq(UserJobBehavior::getUserId, user.getUserId())
                .eq(UserJobBehavior::getAction, "DISLIKE")
                .orderByDesc(UserJobBehavior::getCreatedAt));
        if (behaviors.isEmpty()) return Collections.emptyList();
        List<Long> ids = behaviors.stream().map(UserJobBehavior::getJobId).distinct().toList();
        List<Job> jobs = jobMapper.selectBatchIds(ids);
        return enrichJobs(jobs, user);
    }

    public void recordBehavior(Long userId, Long jobId, String action) {
        Long cnt = behaviorMapper.selectCount(new LambdaQueryWrapper<UserJobBehavior>()
                .eq(UserJobBehavior::getUserId, userId)
                .eq(UserJobBehavior::getJobId, jobId)
                .eq(UserJobBehavior::getAction, action));
        if (cnt == 0) {
            UserJobBehavior b = new UserJobBehavior();
            b.setUserId(userId);
            b.setJobId(jobId);
            b.setAction(action);
            behaviorMapper.insert(b);
        }
    }

    public List<JobDetailVO> enrichJobs(List<Job> jobs, CurrentUser currentUser) {
        if (jobs == null || jobs.isEmpty()) return Collections.emptyList();
        Set<Long> jobIds = jobs.stream().map(Job::getId).collect(Collectors.toSet());
        Set<Long> companyIds = jobs.stream().map(Job::getCompanyId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> hrIds = jobs.stream().map(Job::getHrUserId).filter(Objects::nonNull).collect(Collectors.toSet());

        Map<Long, Company> companyMap = companyIds.isEmpty() ? Map.of() :
                companyMapper.selectBatchIds(companyIds).stream().collect(Collectors.toMap(Company::getId, c -> c));
        Map<Long, SysUser> hrMap = hrIds.isEmpty() ? Map.of() :
                sysUserMapper.selectBatchIds(hrIds).stream().collect(Collectors.toMap(SysUser::getId, u -> u));

        Map<Long, List<JobSkill>> skillMap = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>().in(JobSkill::getJobId, jobIds)
        ).stream().collect(Collectors.groupingBy(JobSkill::getJobId));

        Set<Long> favJobIds = new HashSet<>();
        Set<Long> appliedJobIds = new HashSet<>();
        if (currentUser != null) {
            behaviorMapper.selectList(new LambdaQueryWrapper<UserJobBehavior>()
                    .eq(UserJobBehavior::getUserId, currentUser.getUserId())
                    .eq(UserJobBehavior::getAction, "FAVORITE")
                    .in(UserJobBehavior::getJobId, jobIds))
                    .forEach(b -> favJobIds.add(b.getJobId()));
            jobApplicationMapper.selectList(new LambdaQueryWrapper<JobApplication>()
                    .eq(JobApplication::getStudentUserId, currentUser.getUserId())
                    .in(JobApplication::getJobId, jobIds))
                    .forEach(a -> appliedJobIds.add(a.getJobId()));
        }

        List<JobDetailVO> out = new ArrayList<>();
        for (Job j : jobs) {
            j.setEmbeddingJson(null); // Never leak giant vector payload in list responses
            JobDetailVO vo = new JobDetailVO();
            vo.setJob(j);
            vo.setCompany(companyMap.get(j.getCompanyId()));
            SysUser hr = hrMap.get(j.getHrUserId());
            if (j.getSourcePlatform() != null && !"LOCAL".equalsIgnoreCase(j.getSourcePlatform())) {
                String sp = j.getSourcePlatform().toUpperCase(Locale.ROOT);
                vo.setHrName(switch (sp) {
                    case "V2EX" -> "V2EX 酷工作";
                    case "REMOTIVE" -> "Remotive 认证雇主";
                    case "JOBICY" -> "Jobicy 全球远程";
                    default -> sp + " 公开源";
                });
                vo.setHrTitle("联网实时同步");
            } else {
                vo.setHrName(hr == null ? "招聘负责人" : hr.getRealName());
                vo.setHrTitle(hr == null || hr.getHrTitle() == null || hr.getHrTitle().isBlank() ? "HR" : hr.getHrTitle());
            }
            vo.setWelfareTags(JsonUtil.parseStringList(j.getWelfareTagsJson()));
            vo.setSemanticTags(JsonUtil.parseStringList(j.getSemanticTagsJson()));
            List<JobSkill> js = skillMap.getOrDefault(j.getId(), Collections.emptyList());
            vo.setRequiredSkills(js.stream().filter(x -> "REQUIRED".equals(x.getRequirementType())).toList());
            vo.setPreferredSkills(js.stream().filter(x -> !"REQUIRED".equals(x.getRequirementType())).toList());
            vo.setFavorited(favJobIds.contains(j.getId()));
            vo.setApplied(appliedJobIds.contains(j.getId()));
            out.add(vo);
        }
        return out;
    }

    private void insertJobSkills(Long jobId, List<String> rawSkills, String type, Set<String> seen) {
        for (String raw : rawSkills) {
            if (raw == null || raw.isBlank()) continue;
            var ns = skillNormalizationService.normalize(raw);
            if (seen.add(ns.getNormalizedName())) {
                JobSkill js = new JobSkill();
                js.setJobId(jobId);
                js.setSkillId(ns.getSkillId());
                js.setRawName(ns.getRawName());
                js.setNormalizedName(ns.getNormalizedName());
                js.setRequirementType(type);
                js.setWeight(ns.getWeight());
                jobSkillMapper.insert(js);
            }
        }
    }

    public static String degreeLevelToName(int level) {
        return switch (level) {
            case 1 -> "大专";
            case 3 -> "硕士";
            case 4 -> "博士";
            default -> "本科";
        };
    }
}
