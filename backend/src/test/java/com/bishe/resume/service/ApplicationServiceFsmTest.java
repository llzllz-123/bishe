package com.bishe.resume.service;

import com.bishe.resume.common.BusinessException;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.entity.JobApplication;
import com.bishe.resume.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UT-APP: 投递状态机与面试时间格式校验单元测试")
class ApplicationServiceFsmTest {

    @Mock private JobApplicationMapper applicationMapper;
    @Mock private JobMapper jobMapper;
    @Mock private CompanyMapper companyMapper;
    @Mock private ResumeMapper resumeMapper;
    @Mock private ResumeEducationMapper educationMapper;
    @Mock private ResumeSkillMapper resumeSkillMapper;
    @Mock private MatchResultMapper matchResultMapper;
    @Mock private UserJobBehaviorMapper behaviorMapper;
    @Mock private SysUserMapper sysUserMapper;
    @Mock private MatchEngineService matchEngineService;
    @Mock private JobService jobService;
    @Mock private JobProfileService jobProfileService;

    private ApplicationService applicationService;

    @BeforeEach
    void setUp() {
        applicationService = new ApplicationService(
                applicationMapper, jobMapper, companyMapper, resumeMapper,
                educationMapper, resumeSkillMapper, matchResultMapper, behaviorMapper,
                sysUserMapper, matchEngineService, jobService, jobProfileService
        );
    }

    @Test
    @DisplayName("UT-APP-01: 终态 OFFER / REJECTED 禁止逆向回退，INTERVIEW 支持改期与发 Offer")
    void shouldEnforceApplicationStateMachine() {
        CurrentUser hr = new CurrentUser(2L, "hr_gz", "HR", 1L);

        JobApplication offered = new JobApplication();
        offered.setId(1L);
        offered.setHrUserId(2L);
        offered.setStatus("OFFER");
        when(applicationMapper.selectById(1L)).thenReturn(offered);

        BusinessException ex1 = assertThrows(BusinessException.class,
                () -> applicationService.updateApplicationStatus(1L, "REJECTED", null, null, null, null, hr));
        assertEquals(400, ex1.getCode());

        JobApplication rejected = new JobApplication();
        rejected.setId(2L);
        rejected.setHrUserId(2L);
        rejected.setStatus("REJECTED");
        when(applicationMapper.selectById(2L)).thenReturn(rejected);

        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> applicationService.updateApplicationStatus(2L, "OFFER", null, null, null, null, hr));
        assertEquals(400, ex2.getCode());

        JobApplication interview = new JobApplication();
        interview.setId(3L);
        interview.setHrUserId(2L);
        interview.setStatus("INTERVIEW");
        when(applicationMapper.selectById(3L)).thenReturn(interview);

        assertDoesNotThrow(() -> applicationService.updateApplicationStatus(
                3L, "INTERVIEW", "2026-12-20 14:30", "腾讯会议 123", "改期确认", "", hr));
        assertEquals("INTERVIEW", interview.getStatus());
        assertNotNull(interview.getInterviewTime());
    }

    @Test
    @DisplayName("UT-APP-02: 非法面试时间格式必须返回 400 而非静默改期")
    void shouldRejectInvalidInterviewDateFormat() {
        CurrentUser hr = new CurrentUser(2L, "hr_gz", "HR", 1L);
        JobApplication app = new JobApplication();
        app.setId(4L);
        app.setHrUserId(2L);
        app.setStatus("SCREENED");
        when(applicationMapper.selectById(4L)).thenReturn(app);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> applicationService.updateApplicationStatus(4L, "INTERVIEW", "明天下午三点", "腾讯会议", "", "", hr));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("yyyy-MM-dd HH:mm"));
    }
}
