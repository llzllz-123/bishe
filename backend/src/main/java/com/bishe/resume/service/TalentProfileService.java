package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.ParsedResumeDraft;
import com.bishe.resume.dto.TalentProfileVO;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TalentProfileService {
    private static final String PROFILE_CACHE_PREFIX = "resume:profile:";
    private static final Duration PROFILE_CACHE_TTL = Duration.ofMinutes(30);

    private final ResumeMapper resumeMapper;
    private final ResumeEducationMapper educationMapper;
    private final ResumeExperienceMapper experienceMapper;
    private final ResumeProjectMapper projectMapper;
    private final ResumeSkillMapper skillMapper;
    private final JobApplicationMapper jobApplicationMapper;
    private final MatchResultMapper matchResultMapper;
    private final ResumeAdviceMapper resumeAdviceMapper;
    private final SkillNormalizationService skillNormalizationService;
    private final AiGatewayService aiGatewayService;
    private final StringRedisTemplate redisTemplate;
    private final TransactionTemplate transactionTemplate;

    public List<Resume> listMyResumes(Long userId) {
        List<Resume> list = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                .eq(Resume::getUserId, userId)
                .orderByDesc(Resume::getIsDefault)
                .orderByDesc(Resume::getUpdatedAt));
        list.forEach(r -> r.setEmbeddingJson(null));
        return list;
    }

    public TalentProfileVO getProfile(Long resumeId, CurrentUser currentUser) {
        Resume r = resumeMapper.selectById(resumeId);
        if (r == null) throw new BusinessException(404, "简历不存在");
        assertCanView(r, currentUser);

        String cacheKey = PROFILE_CACHE_PREFIX + resumeId;
        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached != null && !cached.isBlank()) {
                TalentProfileVO vo = JsonUtil.fromJson(cached, TalentProfileVO.class);
                if (vo != null && vo.getResume() != null
                        && Objects.equals(vo.getResume().getContentHash(), r.getContentHash())) {
                    vo.setCacheHit(true);
                    return vo;
                }
            }
        } catch (Exception e) {
            log.warn("Redis read failed, falling back to MySQL: {}", e.getMessage());
        }

        TalentProfileVO vo = assembleProfile(r);
        vo.setCacheHit(false);
        writeCacheSafely(cacheKey, vo);
        return vo;
    }

    public TalentProfileVO saveOrUpdateResumeFromDraft(
            Long resumeId,
            Long userId,
            Long parseTaskId,
            String sourcePath,
            String sourceName,
            String sourceType,
            String aiModel,
            ParsedResumeDraft draft) {
        // Keep DB transaction strictly scoped to local persistence; run Ollama embedding rebuild outside transaction
        Long savedResumeId = transactionTemplate.execute(status -> persistResumeInTransaction(
                resumeId, userId, parseTaskId, sourcePath, sourceName, sourceType, aiModel, draft));
        return rebuildProfileEmbeddingAndCache(savedResumeId);
    }

    private Long persistResumeInTransaction(
            Long resumeId,
            Long userId,
            Long parseTaskId,
            String sourcePath,
            String sourceName,
            String sourceType,
            String aiModel,
            ParsedResumeDraft draft) {
        Resume r;
        boolean isNew = (resumeId == null);
        if (isNew) {
            r = new Resume();
            r.setUserId(userId);
            Long count = resumeMapper.selectCount(new LambdaQueryWrapper<Resume>().eq(Resume::getUserId, userId));
            r.setIsDefault(count == 0 ? 1 : 0);
            r.setIsPublic(1);
            r.setParseTaskId(parseTaskId);
            r.setSourceFilePath(sourcePath == null ? "" : sourcePath);
            r.setSourceFileName(sourceName == null ? "" : sourceName);
            r.setSourceFileType(sourceType == null ? "" : sourceType);
            r.setAiModel(aiModel == null ? "" : aiModel);
        } else {
            r = resumeMapper.selectById(resumeId);
            if (r == null) throw new BusinessException(404, "简历不存在");
            if (!Objects.equals(r.getUserId(), userId)) {
                throw new BusinessException(403, "无权修改他人的简历");
            }
        }

        r.setTitle(nonBlank(draft.getTitle(), nonBlank(draft.getCandidateName(), "我的简历") + "的简历"));
        r.setCandidateName(nullToEmpty(draft.getCandidateName()));
        r.setGender(nullToEmpty(draft.getGender()));
        r.setAge(draft.getAge());
        r.setPhone(nullToEmpty(draft.getPhone()));
        r.setEmail(nullToEmpty(draft.getEmail()));
        r.setCurrentCity(nullToEmpty(draft.getCurrentCity()));
        int degreeLv = draft.getHighestDegreeLevel() == null ? 2 : Math.max(1, Math.min(4, draft.getHighestDegreeLevel()));
        r.setHighestDegreeLevel(degreeLv);
        r.setHighestDegreeName(JobService.degreeLevelToName(degreeLv));
        r.setGraduationYear(draft.getGraduationYear());
        r.setTotalExpYears(draft.getTotalExpYears() == null ? BigDecimal.ZERO : draft.getTotalExpYears());
        r.setExpectedPosition(nullToEmpty(draft.getExpectedPosition()));
        r.setExpectedCity(nonBlank(draft.getExpectedCity(), nonBlank(draft.getCurrentCity(), "广州")));
        r.setExpectedSalaryMin(draft.getExpectedSalaryMin() == null ? 8 : draft.getExpectedSalaryMin());
        r.setExpectedSalaryMax(draft.getExpectedSalaryMax() == null
                ? Math.max(r.getExpectedSalaryMin() + 4, 14)
                : Math.max(r.getExpectedSalaryMin(), draft.getExpectedSalaryMax()));
        r.setJobType(nonBlank(draft.getJobType(), "CAMPUS").toUpperCase(Locale.ROOT));
        r.setSelfSummary(nullToEmpty(draft.getSelfSummary()));
        r.setCertificatesJson(JsonUtil.toJson(draft.getCertificates() == null ? List.of() : draft.getCertificates()));

        if (isNew) {
            resumeMapper.insert(r);
        } else {
            resumeMapper.updateById(r);
            educationMapper.delete(new LambdaQueryWrapper<ResumeEducation>().eq(ResumeEducation::getResumeId, r.getId()));
            experienceMapper.delete(new LambdaQueryWrapper<ResumeExperience>().eq(ResumeExperience::getResumeId, r.getId()));
            projectMapper.delete(new LambdaQueryWrapper<ResumeProject>().eq(ResumeProject::getResumeId, r.getId()));
            skillMapper.delete(new LambdaQueryWrapper<ResumeSkill>().eq(ResumeSkill::getResumeId, r.getId()));
        }

        // Insert normalized child records
        if (draft.getEducations() != null) {
            for (var e : draft.getEducations()) {
                if (e == null || isBlank(e.getSchoolName())) continue;
                ResumeEducation edu = new ResumeEducation();
                edu.setResumeId(r.getId());
                edu.setSchoolName(e.getSchoolName().trim());
                edu.setMajor(nullToEmpty(e.getMajor()));
                int dl = e.getDegreeLevel() == null ? degreeLv : e.getDegreeLevel();
                edu.setDegreeLevel(dl);
                edu.setDegreeName(JobService.degreeLevelToName(dl));
                edu.setStartDate(nullToEmpty(e.getStartDate()));
                edu.setEndDate(nullToEmpty(e.getEndDate()));
                edu.setGpaOrRank(nullToEmpty(e.getGpaOrRank()));
                edu.setDescription(nullToEmpty(e.getDescription()));
                educationMapper.insert(edu);
            }
        }
        if (draft.getExperiences() != null) {
            for (var ex : draft.getExperiences()) {
                if (ex == null || isBlank(ex.getCompanyName())) continue;
                ResumeExperience exp = new ResumeExperience();
                exp.setResumeId(r.getId());
                exp.setCompanyName(ex.getCompanyName().trim());
                exp.setJobTitle(nullToEmpty(ex.getJobTitle()));
                exp.setIndustry(nullToEmpty(ex.getIndustry()));
                exp.setStartDate(nullToEmpty(ex.getStartDate()));
                exp.setEndDate(nullToEmpty(ex.getEndDate()));
                exp.setIsInternship(ex.getIsInternship() == null ? 1 : ex.getIsInternship());
                exp.setDescription(nullToEmpty(ex.getDescription()));
                experienceMapper.insert(exp);
            }
        }
        if (draft.getProjects() != null) {
            for (var pr : draft.getProjects()) {
                if (pr == null || isBlank(pr.getProjectName())) continue;
                ResumeProject proj = new ResumeProject();
                proj.setResumeId(r.getId());
                proj.setProjectName(pr.getProjectName().trim());
                proj.setRoleName(nullToEmpty(pr.getRoleName()));
                proj.setTechStack(nullToEmpty(pr.getTechStack()));
                proj.setStartDate(nullToEmpty(pr.getStartDate()));
                proj.setEndDate(nullToEmpty(pr.getEndDate()));
                proj.setDescription(nullToEmpty(pr.getDescription()));
                proj.setAchievements(nullToEmpty(pr.getAchievements()));
                projectMapper.insert(proj);
            }
        }

        // Normalize & deduplicate skills
        Set<String> seenSkill = new LinkedHashSet<>();
        if (draft.getSkills() != null) {
            for (var sk : draft.getSkills()) {
                if (sk == null || isBlank(sk.getRawName())) continue;
                var ns = skillNormalizationService.normalize(sk.getRawName());
                if (seenSkill.add(ns.getNormalizedName())) {
                    ResumeSkill rs = new ResumeSkill();
                    rs.setResumeId(r.getId());
                    rs.setSkillId(ns.getSkillId());
                    rs.setRawName(ns.getRawName());
                    rs.setNormalizedName(ns.getNormalizedName());
                    rs.setCategory(ns.getCategory());
                    rs.setProficiency(nonBlank(sk.getProficiency(), "熟悉"));
                    rs.setWeight(ns.getWeight());
                    skillMapper.insert(rs);
                }
            }
        }

        // Build semantic tags & summary
        List<String> tags = new ArrayList<>();
        if (draft.getSemanticTags() != null && !draft.getSemanticTags().isEmpty()) {
            tags.addAll(draft.getSemanticTags());
        } else {
            seenSkill.stream().limit(5).forEach(tags::add);
        }
        r.setSemanticTagsJson(JsonUtil.toJson(tags));
        r.setProfileSummary(nonBlank(draft.getProfileSummary(), buildDefaultSummary(r, seenSkill)));
        resumeMapper.updateById(r);

        return r.getId();
    }

    public TalentProfileVO rebuildProfileEmbeddingAndCache(Long resumeId) {
        Resume r = resumeMapper.selectById(resumeId);
        if (r == null) throw new BusinessException(404, "简历不存在");

        List<ResumeEducation> edus = educationMapper.selectList(new LambdaQueryWrapper<ResumeEducation>().eq(ResumeEducation::getResumeId, resumeId));
        List<ResumeExperience> exps = experienceMapper.selectList(new LambdaQueryWrapper<ResumeExperience>().eq(ResumeExperience::getResumeId, resumeId));
        List<ResumeProject> projs = projectMapper.selectList(new LambdaQueryWrapper<ResumeProject>().eq(ResumeProject::getResumeId, resumeId));
        List<ResumeSkill> skills = skillMapper.selectList(new LambdaQueryWrapper<ResumeSkill>().eq(ResumeSkill::getResumeId, resumeId));

        int completeness = calculateCompleteness(r, edus, exps, projs, skills);
        r.setCompletenessScore(completeness);

        String semanticDoc = buildSemanticText(r, edus, exps, projs, skills);
        String newHash = JsonUtil.sha256(semanticDoc);

        // Reuse existing embedding if content hash did not change (cost/latency optimization)
        if (!newHash.equals(r.getContentHash()) || r.getEmbeddingJson() == null || r.getEmbeddingJson().isBlank()) {
            float[] vec = aiGatewayService.embedText(semanticDoc);
            if (vec != null && vec.length > 0) {
                r.setEmbeddingJson(JsonUtil.toJson(vec));
                r.setEmbeddingModel("bge-m3:latest");
            }
            r.setContentHash(newHash);
        }
        resumeMapper.updateById(r);

        TalentProfileVO vo = assembleProfile(r, edus, exps, projs, skills);
        vo.setCacheHit(false);
        writeCacheSafely(PROFILE_CACHE_PREFIX + resumeId, vo);
        bumpResumeMatchVersion(resumeId);
        return vo;
    }

    @Transactional
    public void setDefaultResume(Long resumeId, CurrentUser user) {
        Resume r = resumeMapper.selectById(resumeId);
        if (r == null) throw new BusinessException(404, "简历不存在");
        if (!Objects.equals(r.getUserId(), user.getUserId())) throw new BusinessException(403, "无权操作他人简历");

        List<Resume> mine = resumeMapper.selectList(new LambdaQueryWrapper<Resume>().eq(Resume::getUserId, user.getUserId()));
        for (Resume item : mine) {
            item.setIsDefault(Objects.equals(item.getId(), resumeId) ? 1 : 0);
            resumeMapper.updateById(item);
            evictCache(item.getId());
        }
    }

    public void updatePublicStatus(Long resumeId, boolean isPublic, CurrentUser user) {
        Resume r = resumeMapper.selectById(resumeId);
        if (r == null) throw new BusinessException(404, "简历不存在");
        if (!Objects.equals(r.getUserId(), user.getUserId())) throw new BusinessException(403, "无权操作他人简历");
        r.setIsPublic(isPublic ? 1 : 0);
        resumeMapper.updateById(r);
        evictCache(resumeId);
    }

    @Transactional
    public void deleteResume(Long resumeId, CurrentUser user) {
        Resume r = resumeMapper.selectById(resumeId);
        if (r == null) throw new BusinessException(404, "简历不存在");
        if (!Objects.equals(r.getUserId(), user.getUserId()) && !"ADMIN".equals(user.getRole())) {
            throw new BusinessException(403, "无权删除他人简历");
        }
        Long activeApps = jobApplicationMapper.selectCount(new LambdaQueryWrapper<JobApplication>()
                .eq(JobApplication::getResumeId, resumeId)
                .in(JobApplication::getStatus, List.of("PENDING", "SCREENED", "INTERVIEW")));
        if (activeApps != null && activeApps > 0) {
            throw new BusinessException(400, "该简历存在进行中的求职投递，暂不可删除");
        }
        educationMapper.delete(new LambdaQueryWrapper<ResumeEducation>().eq(ResumeEducation::getResumeId, resumeId));
        experienceMapper.delete(new LambdaQueryWrapper<ResumeExperience>().eq(ResumeExperience::getResumeId, resumeId));
        projectMapper.delete(new LambdaQueryWrapper<ResumeProject>().eq(ResumeProject::getResumeId, resumeId));
        skillMapper.delete(new LambdaQueryWrapper<ResumeSkill>().eq(ResumeSkill::getResumeId, resumeId));
        matchResultMapper.delete(new LambdaQueryWrapper<MatchResult>().eq(MatchResult::getResumeId, resumeId));
        resumeAdviceMapper.delete(new LambdaQueryWrapper<ResumeAdvice>().eq(ResumeAdvice::getResumeId, resumeId));
        boolean wasDefault = r.getIsDefault() != null && r.getIsDefault() == 1;
        Long ownerId = r.getUserId();
        resumeMapper.deleteById(resumeId);
        if (wasDefault && ownerId != null) {
            Resume nextDefault = resumeMapper.selectOne(new LambdaQueryWrapper<Resume>()
                    .eq(Resume::getUserId, ownerId)
                    .orderByDesc(Resume::getUpdatedAt)
                    .last("LIMIT 1"));
            if (nextDefault != null) {
                nextDefault.setIsDefault(1);
                resumeMapper.updateById(nextDefault);
                evictCache(nextDefault.getId());
            }
        }
        evictCache(resumeId);
    }

    public void evictCache(Long resumeId) {
        try {
            redisTemplate.delete(PROFILE_CACHE_PREFIX + resumeId);
            bumpResumeMatchVersion(resumeId);
        } catch (Exception ignored) {}
    }

    private void bumpResumeMatchVersion(Long resumeId) {
        try {
            redisTemplate.opsForValue().increment(JobProfileService.MATCH_RESUME_VER_PREFIX + resumeId);
        } catch (Exception ignored) {}
    }

    private TalentProfileVO assembleProfile(Resume r) {
        Long id = r.getId();
        return assembleProfile(
                r,
                educationMapper.selectList(new LambdaQueryWrapper<ResumeEducation>().eq(ResumeEducation::getResumeId, id)),
                experienceMapper.selectList(new LambdaQueryWrapper<ResumeExperience>().eq(ResumeExperience::getResumeId, id)),
                projectMapper.selectList(new LambdaQueryWrapper<ResumeProject>().eq(ResumeProject::getResumeId, id)),
                skillMapper.selectList(new LambdaQueryWrapper<ResumeSkill>().eq(ResumeSkill::getResumeId, id))
        );
    }

    private TalentProfileVO assembleProfile(
            Resume r,
            List<ResumeEducation> edus,
            List<ResumeExperience> exps,
            List<ResumeProject> projs,
            List<ResumeSkill> skills) {
        boolean hasVec = r.getEmbeddingJson() != null && r.getEmbeddingJson().length() > 20;
        Resume safe = JsonUtil.fromJson(JsonUtil.toJson(r), Resume.class);
        if (safe != null) {
            safe.setEmbeddingJson(null);
            safe.setSourceFilePath(null);
        }

        TalentProfileVO vo = new TalentProfileVO();
        vo.setResume(safe);
        vo.setCertificates(JsonUtil.parseStringList(r.getCertificatesJson()));
        vo.setSemanticTags(JsonUtil.parseStringList(r.getSemanticTagsJson()));
        vo.setEducations(edus);
        vo.setExperiences(exps);
        vo.setProjects(projs);
        vo.setSkills(skills);
        vo.setHasEmbedding(hasVec);

        Map<String, Long> dist = skills.stream()
                .collect(Collectors.groupingBy(
                        s -> translateCategory(s.getCategory()),
                        LinkedHashMap::new,
                        Collectors.counting()
                ));
        vo.setSkillCategoryDistribution(dist);
        vo.setAbilityRadar(buildAbilityRadar(r, edus, exps, projs, skills));
        return vo;
    }

    private List<Map<String, Object>> buildAbilityRadar(
            Resume r,
            List<ResumeEducation> edus,
            List<ResumeExperience> exps,
            List<ResumeProject> projs,
            List<ResumeSkill> skills) {
        int skillBreadth = Math.min(100, skills.size() * 9 + 20);
        long advancedSkills = skills.stream().filter(s -> "熟练".equals(s.getProficiency()) || "精通".equals(s.getProficiency())).count();
        int skillDepth = Math.min(100, (int) (advancedSkills * 14 + 30));
        int projectScore = Math.min(100, projs.size() * 28 + 30);
        int expScore = Math.min(100, (int) (exps.size() * 25 + (r.getTotalExpYears() == null ? 0 : r.getTotalExpYears().doubleValue() * 18) + 25));
        int eduScore = switch (r.getHighestDegreeLevel() == null ? 2 : r.getHighestDegreeLevel()) {
            case 4 -> 98;
            case 3 -> 90;
            case 2 -> 80;
            default -> 68;
        };
        int completeness = r.getCompletenessScore() == null ? 60 : r.getCompletenessScore();

        return List.of(
                Map.of("name", "技术广度", "value", skillBreadth),
                Map.of("name", "技术深度", "value", skillDepth),
                Map.of("name", "项目实战", "value", projectScore),
                Map.of("name", "实习/工作", "value", expScore),
                Map.of("name", "教育背景", "value", eduScore),
                Map.of("name", "档案完整度", "value", completeness)
        );
    }

    private int calculateCompleteness(
            Resume r,
            List<ResumeEducation> edus,
            List<ResumeExperience> exps,
            List<ResumeProject> projs,
            List<ResumeSkill> skills) {
        int score = 0;
        if (!isBlank(r.getCandidateName())) score += 10;
        if (!isBlank(r.getPhone()) || !isBlank(r.getEmail())) score += 10;
        if (!isBlank(r.getExpectedPosition()) && !isBlank(r.getExpectedCity())) score += 15;
        if (!edus.isEmpty()) score += 15;
        if (!skills.isEmpty()) score += Math.min(20, skills.size() * 3 + 5);
        if (!projs.isEmpty()) score += 15;
        if (!exps.isEmpty()) score += 10;
        if (!isBlank(r.getSelfSummary())) score += 5;
        return Math.min(100, score);
    }

    private String buildSemanticText(
            Resume r,
            List<ResumeEducation> edus,
            List<ResumeExperience> exps,
            List<ResumeProject> projs,
            List<ResumeSkill> skills) {
        StringBuilder sb = new StringBuilder();
        sb.append("期望岗位:").append(nullToEmpty(r.getExpectedPosition()))
          .append(" 求职类型:").append(nullToEmpty(r.getJobType()))
          .append(" 期望城市:").append(nullToEmpty(r.getExpectedCity()))
          .append(" 学历:").append(nullToEmpty(r.getHighestDegreeName())).append("\n");
        sb.append("核心技能:").append(skills.stream().map(ResumeSkill::getNormalizedName).collect(Collectors.joining(","))).append("\n");
        for (ResumeEducation e : edus) {
            sb.append("教育:").append(e.getSchoolName()).append(" ").append(e.getMajor()).append(" ").append(e.getDegreeName()).append("\n");
        }
        for (ResumeExperience ex : exps) {
            sb.append("经历:").append(ex.getCompanyName()).append(" ").append(ex.getJobTitle()).append(" ").append(ex.getDescription()).append("\n");
        }
        for (ResumeProject p : projs) {
            sb.append("项目:").append(p.getProjectName()).append(" 技术栈:").append(p.getTechStack())
              .append(" 描述:").append(p.getDescription()).append(" 成果:").append(p.getAchievements()).append("\n");
        }
        sb.append("自我评价:").append(nullToEmpty(r.getSelfSummary()));
        return sb.toString();
    }

    private String buildDefaultSummary(Resume r, Set<String> skills) {
        String topSkills = skills.stream().limit(4).collect(Collectors.joining("、"));
        return String.format("%s学历，意向%s（%s），核心技术栈覆盖%s。",
                nonBlank(r.getHighestDegreeName(), "本科"),
                nonBlank(r.getExpectedPosition(), "软件研发"),
                nonBlank(r.getExpectedCity(), "广州"),
                topSkills.isEmpty() ? "待完善" : topSkills);
    }

    public void assertOwnerOrAdmin(Long resumeId, CurrentUser user) {
        Resume r = resumeMapper.selectById(resumeId);
        if (r == null) throw new BusinessException(404, "简历不存在");
        if (!"ADMIN".equals(user.getRole()) && !Objects.equals(r.getUserId(), user.getUserId())) {
            throw new BusinessException(403, "无权操作他人简历");
        }
    }

    private void assertCanView(Resume r, CurrentUser user) {
        if ("ADMIN".equals(user.getRole())) return;
        if (Objects.equals(r.getUserId(), user.getUserId())) return;
        if ("HR".equals(user.getRole()) && r.getIsPublic() != null && r.getIsPublic() == 1) return;
        throw new BusinessException(403, "无权查看该简历");
    }

    private void writeCacheSafely(String key, TalentProfileVO vo) {
        try {
            redisTemplate.opsForValue().set(key, JsonUtil.toJson(vo), PROFILE_CACHE_TTL);
        } catch (Exception e) {
            log.warn("Redis cache write skipped: {}", e.getMessage());
        }
    }

    private String translateCategory(String cat) {
        if (cat == null) return "通用能力";
        return switch (cat.toUpperCase(Locale.ROOT)) {
            case "BACKEND" -> "后端开发";
            case "FRONTEND" -> "前端开发";
            case "DATABASE" -> "数据库与缓存";
            case "AI_DATA" -> "AI与数据";
            case "DEVOPS" -> "运维与云原生";
            case "MOBILE" -> "移动开发";
            case "TESTING" -> "软件测试";
            case "PRODUCT" -> "产品与项目";
            case "DESIGN" -> "视觉与创意";
            case "ACCOUNTING" -> "财务与审计";
            case "FINANCE" -> "金融与风控";
            case "HR_ADMIN" -> "人力与行政";
            case "OPERATION" -> "运营与电商";
            case "SALES" -> "销售与商务";
            case "MARKETING" -> "市场与公关";
            case "HARDWARE" -> "硬件与芯片";
            case "MANUFACTURING" -> "机械与制造";
            case "SUPPLY_CHAIN" -> "供应链物流";
            case "MEDICAL" -> "医疗与制药";
            case "EDUCATION" -> "教育与科研";
            case "LAW_CONSULT" -> "法务与咨询";
            case "MEDIA_ARCH" -> "传媒与工程";
            default -> "通用基础";
        };
    }

    private boolean isBlank(String s) { return s == null || s.isBlank(); }
    private String nullToEmpty(String s) { return s == null ? "" : s.trim(); }
    private String nonBlank(String s, String def) { return isBlank(s) ? def : s.trim(); }
}
