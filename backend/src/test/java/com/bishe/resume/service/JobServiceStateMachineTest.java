package com.bishe.resume.service;

import com.bishe.resume.common.BusinessException;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.entity.Job;
import com.bishe.resume.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UT-JOB: 岗位状态机权限与未发布详情隔离单元测试")
class JobServiceStateMachineTest {

    @Mock private JobMapper jobMapper;
    @Mock private JobSkillMapper jobSkillMapper;
    @Mock private CompanyMapper companyMapper;
    @Mock private SysUserMapper sysUserMapper;
    @Mock private UserJobBehaviorMapper behaviorMapper;
    @Mock private JobApplicationMapper jobApplicationMapper;
    @Mock private ResumeMapper resumeMapper;
    @Mock private SkillNormalizationService skillNormalizationService;
    @Mock private JobProfileService jobProfileService;
    @Mock private AiGatewayService aiGatewayService;
    @Mock private JobCategoryService jobCategoryService;

    private JobService jobService;

    @BeforeEach
    void setUp() {
        jobService = new JobService(
                jobMapper, jobSkillMapper, companyMapper, sysUserMapper,
                behaviorMapper, jobApplicationMapper, resumeMapper,
                skillNormalizationService, jobProfileService, aiGatewayService, jobCategoryService
        );
    }

    @Test
    @DisplayName("UT-JOB-01: HR 严禁绕过管理员审核直接将 PENDING_REVIEW 或 REJECTED 岗位上架")
    void hrCannotBypassReviewToPublish() {
        CurrentUser hr = new CurrentUser(2L, "hr_gz", "HR", 1L);

        Job pending = new Job();
        pending.setId(101L);
        pending.setHrUserId(2L);
        pending.setStatus("PENDING_REVIEW");
        when(jobMapper.selectById(101L)).thenReturn(pending);

        BusinessException ex1 = assertThrows(BusinessException.class,
                () -> jobService.updateJobStatus(101L, "PUBLISHED", hr));
        assertEquals(403, ex1.getCode());

        Job rejected = new Job();
        rejected.setId(102L);
        rejected.setHrUserId(2L);
        rejected.setStatus("REJECTED");
        rejected.setRejectReason("薪资不合规");
        when(jobMapper.selectById(102L)).thenReturn(rejected);

        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> jobService.updateJobStatus(102L, "PUBLISHED", hr));
        assertEquals(403, ex2.getCode());

        verify(jobMapper, never()).updateById(any(Job.class));
    }

    @Test
    @DisplayName("UT-JOB-02: HR 对已审过并主动下架的岗位可重新上架，未审过的下架岗位不可直接上架")
    void hrCanReopenPreviouslyPublishedJobOnly() {
        CurrentUser hr = new CurrentUser(2L, "hr_gz", "HR", 1L);

        Job neverPublishedOffline = new Job();
        neverPublishedOffline.setId(103L);
        neverPublishedOffline.setHrUserId(2L);
        neverPublishedOffline.setStatus("OFFLINE");
        neverPublishedOffline.setPublishedAt(null);
        when(jobMapper.selectById(103L)).thenReturn(neverPublishedOffline);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> jobService.updateJobStatus(103L, "PUBLISHED", hr));
        assertEquals(403, ex.getCode());

        Job approvedOffline = new Job();
        approvedOffline.setId(104L);
        approvedOffline.setHrUserId(2L);
        approvedOffline.setStatus("OFFLINE");
        approvedOffline.setPublishedAt(LocalDateTime.now().minusDays(1));
        when(jobMapper.selectById(104L)).thenReturn(approvedOffline);

        assertDoesNotThrow(() -> jobService.updateJobStatus(104L, "PUBLISHED", hr));
        assertEquals("PUBLISHED", approvedOffline.getStatus());
        verify(jobMapper, times(1)).updateById(approvedOffline);
        verify(jobProfileService, times(1)).evictAllMatchCaches();
    }

    @Test
    @DisplayName("UT-JOB-03: 未登录或学生不可枚举查看未发布/下架岗位详情")
    void nonPublishedJobDetailBlockedForPublicAndStudents() {
        Job pending = new Job();
        pending.setId(105L);
        pending.setHrUserId(2L);
        pending.setStatus("PENDING_REVIEW");
        when(jobMapper.selectById(105L)).thenReturn(pending);

        BusinessException exAnon = assertThrows(BusinessException.class, () -> jobService.getDetail(105L, null));
        assertEquals(404, exAnon.getCode());

        CurrentUser student = new CurrentUser(5L, "student1", "STUDENT", null);
        BusinessException exStu = assertThrows(BusinessException.class, () -> jobService.getDetail(105L, student));
        assertEquals(404, exStu.getCode());

        verify(jobMapper, never()).incrementViewCount(any());
    }
}
