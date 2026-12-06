package com.bishe.resume.service;

import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UT-MATCH: 六维加权融合计分、软硬约束降权与 AI 降级单元测试")
class MatchEngineScoringTest {

    @Mock private ResumeMapper resumeMapper;
    @Mock private ResumeEducationMapper educationMapper;
    @Mock private ResumeExperienceMapper experienceMapper;
    @Mock private ResumeProjectMapper projectMapper;
    @Mock private ResumeSkillMapper resumeSkillMapper;
    @Mock private JobMapper jobMapper;
    @Mock private JobSkillMapper jobSkillMapper;
    @Mock private MatchResultMapper matchResultMapper;
    @Mock private UserJobBehaviorMapper behaviorMapper;
    @Mock private JobApplicationMapper applicationMapper;
    @Mock private SysConfigMapper sysConfigMapper;
    @Mock private TalentProfileService talentProfileService;
    @Mock private JobProfileService jobProfileService;
    @Mock private JobService jobService;
    @Mock private AdminService adminService;
    @Mock private AiGatewayService aiGatewayService;
    @Mock private SkillNormalizationService skillNormalizationService;
    @Mock private StringRedisTemplate redisTemplate;

    private MatchEngineService engine;

    @BeforeEach
    void setUp() {
        engine = new MatchEngineService(
                resumeMapper, educationMapper, experienceMapper, projectMapper, resumeSkillMapper,
                jobMapper, jobSkillMapper, matchResultMapper, behaviorMapper, applicationMapper, sysConfigMapper,
                talentProfileService, jobProfileService, jobService, adminService, aiGatewayService,
                skillNormalizationService, redisTemplate
        );
    }

    private MatchEngineService.ResumeBundle sampleBundle() {
        Resume r = new Resume();
        r.setId(1L);
        r.setUserId(5L);
        r.setCandidateName("李同学");
        r.setHighestDegreeLevel(2); // 本科
        r.setHighestDegreeName("本科");
        r.setTotalExpYears(new BigDecimal("0.5"));
        r.setExpectedPosition("Java后端开发工程师");
        r.setExpectedCity("广州");
        r.setExpectedSalaryMin(10);
        r.setExpectedSalaryMax(16);

        ResumeSkill s1 = new ResumeSkill();
        s1.setNormalizedName("Java");
        s1.setProficiency("熟练");
        ResumeSkill s2 = new ResumeSkill();
        s2.setNormalizedName("Spring Boot");
        s2.setProficiency("熟练");
        ResumeSkill s3 = new ResumeSkill();
        s3.setNormalizedName("MySQL");
        s3.setProficiency("熟悉");

        ResumeProject p = new ResumeProject();
        p.setProjectName("智能招聘推荐系统");
        p.setTechStack("Java, Spring Boot, MySQL, Redis");
        p.setDescription("基于 Spring Boot 和 MySQL 实现高并发推荐");

        MatchEngineService.ResumeBundle bundle = new MatchEngineService.ResumeBundle();
        bundle.setResume(r);
        bundle.setEducations(List.of());
        bundle.setExperiences(List.of());
        bundle.setProjects(List.of(p));
        bundle.setSkills(List.of(s1, s2, s3));
        bundle.setVector(new float[]{1.0f, 0.0f, 0.0f, 0.0f});
        bundle.setCandSkillProfMap(Map.of("java", 0.96, "spring boot", 0.96, "mysql", 0.90, "redis", 0.85));
        bundle.setExpAndProjTextLower("java后端开发工程师 智能招聘推荐系统 java, spring boot, mysql, redis");
        return bundle;
    }

    private Job sampleJob(int degreeLevel, int expMinYears) {
        Job j = new Job();
        j.setId(10L);
        j.setTitle("Java后端开发工程师");
        j.setCategory("Java后端");
        j.setCity("广州");
        j.setDegreeLevel(degreeLevel);
        j.setExpMinYears(expMinYears);
        j.setSalaryMin(12);
        j.setSalaryMax(18);
        return j;
    }

    private List<JobSkill> sampleJobSkills() {
        JobSkill req1 = new JobSkill();
        req1.setNormalizedName("Java");
        req1.setRequirementType("REQUIRED");
        req1.setWeight(BigDecimal.ONE);

        JobSkill req2 = new JobSkill();
        req2.setNormalizedName("Spring Boot");
        req2.setRequirementType("REQUIRED");
        req2.setWeight(BigDecimal.ONE);

        JobSkill pref1 = new JobSkill();
        pref1.setNormalizedName("Docker");
        pref1.setRequirementType("PREFERRED");
        pref1.setWeight(BigDecimal.ONE);

        return List.of(req1, req2, pref1);
    }

    @Test
    @DisplayName("UT-MATCH-01: 六维加权公式精确一致（总分 = 六维加权和 × 约束系数）")
    void shouldComputeExactWeightedTotalScore() {
        var bundle = sampleBundle();
        var job = sampleJob(2, 0);
        var weights = new MatchEngineService.WeightConfig();
        // Cosine = 0.85 -> stretched semanticScore = 100.0
        float[] jobVec = new float[]{0.85f, (float) Math.sqrt(1 - 0.85 * 0.85), 0.0f, 0.0f};

        MatchItemVO vo = engine.computePairMatch(bundle, job, sampleJobSkills(), jobVec, weights, false, null);

        assertTrue(vo.isQualified());
        assertEquals(1.0, vo.getConstraintPenalty(), 0.001);
        assertFalse(vo.isDegraded());
        assertEquals(100.0, vo.getSemanticScore(), 0.05);
        assertEquals(List.of("Java", "Spring Boot"), vo.getMatchedRequiredSkills());
        assertEquals(List.of("Docker"), vo.getMissingPreferredSkills());

        double expected = weights.getSemantic() * vo.getSemanticScore()
                + weights.getSkill() * vo.getSkillScore()
                + weights.getExperience() * vo.getExperienceScore()
                + weights.getEducation() * vo.getEducationScore()
                + weights.getCity() * vo.getCityScore()
                + weights.getSalary() * vo.getSalaryScore();
        assertEquals(expected * vo.getConstraintPenalty(), vo.getTotalScore(), 0.05);
    }

    @Test
    @DisplayName("UT-MATCH-02: 学历与经验不达标触发软硬约束降权并输出预警")
    void shouldPenalizeWhenHardConstraintsFail() {
        var bundle = sampleBundle(); // 本科, 0.5年
        var seniorJob = sampleJob(3, 3); // 硕士, 3年经验
        var weights = new MatchEngineService.WeightConfig();
        float[] jobVec = new float[]{0.80f, 0.60f, 0.0f, 0.0f};

        MatchItemVO vo = engine.computePairMatch(bundle, seniorJob, sampleJobSkills(), jobVec, weights, false, null);

        assertFalse(vo.isQualified());
        assertTrue(vo.getConstraintPenalty() < 0.70, "学历+经验双缺口应显著降权");
        assertEquals(2, vo.getConstraintWarnings().size(), "应同时给出学历差距与经验差距预警");
    }

    @Test
    @DisplayName("UT-MATCH-03: mockFailure=true 时自动降级至规则+词典模式且仍正常出分")
    void shouldDegradeGracefullyWhenAiMockFailureEnabled() {
        var bundle = sampleBundle();
        var job = sampleJob(2, 0);
        var weights = new MatchEngineService.WeightConfig();

        MatchItemVO vo = engine.computePairMatch(bundle, job, sampleJobSkills(), null, weights, true, null);

        assertTrue(vo.isDegraded());
        assertNull(vo.getRawCosineSimilarity());
        assertTrue(vo.getSemanticScore() > 0 && vo.getTotalScore() > 0);
        assertTrue(vo.getRuleSummary().contains("降级"));
    }
}
