package com.bishe.resume.service;

import com.bishe.resume.common.BusinessException;
import com.bishe.resume.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UT-CFG: 系统配置白名单与推荐权重数值边界校验单元测试")
class AdminConfigValidationTest {

    @Mock private SysUserMapper sysUserMapper;
    @Mock private JobMapper jobMapper;
    @Mock private ResumeMapper resumeMapper;
    @Mock private SkillDictMapper skillDictMapper;
    @Mock private ResumeParseTaskMapper taskMapper;
    @Mock private SysConfigMapper sysConfigMapper;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;

    private AdminService adminService;

    @BeforeEach
    void setUp() {
        adminService = new AdminService(
                sysUserMapper, jobMapper, resumeMapper, skillDictMapper,
                taskMapper, sysConfigMapper, redisTemplate
        );
    }

    @Test
    @DisplayName("UT-CFG-01: 拒绝 Infinity/NaN/负数/越界权重与未知配置键")
    void shouldRejectInvalidWeightsAndUnknownKeys() {
        assertThrows(BusinessException.class,
                () -> adminService.updateConfig("match.weight.semantic", "Infinity"));
        assertThrows(BusinessException.class,
                () -> adminService.updateConfig("match.weight.skill", "NaN"));
        assertThrows(BusinessException.class,
                () -> adminService.updateConfig("match.weight.city", "-0.2"));
        assertThrows(BusinessException.class,
                () -> adminService.updateConfig("match.weight.salary", "999"));
        assertThrows(BusinessException.class,
                () -> adminService.updateConfig("unknown.dangerous.key", "1"));
        assertThrows(BusinessException.class,
                () -> adminService.updateConfig("ai.provider", "invalid_llm"));
    }

    @Test
    @DisplayName("UT-CFG-02: 合法权重更新通过 O(1) 版本自增失效缓存而非 KEYS *")
    void shouldBumpCacheVersionInsteadOfKeysScan() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(sysConfigMapper.selectById("match.weight.semantic")).thenReturn(null);

        assertDoesNotThrow(() -> adminService.updateConfig("match.weight.semantic", "0.40"));

        verify(valueOperations, times(1)).increment(JobProfileService.MATCH_CATALOG_VER_KEY);
        verify(redisTemplate, never()).keys(anyString());
    }
}
