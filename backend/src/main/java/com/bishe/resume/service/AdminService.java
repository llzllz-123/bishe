package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.config.JwtAuthFilter;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.ResumeParseTask;
import com.bishe.resume.entity.SysConfig;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.mapper.JobMapper;
import com.bishe.resume.mapper.ResumeMapper;
import com.bishe.resume.mapper.ResumeParseTaskMapper;
import com.bishe.resume.mapper.SkillDictMapper;
import com.bishe.resume.mapper.SysConfigMapper;
import com.bishe.resume.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminService {
    private static final Set<String> ALLOWED_CONFIG_KEYS = Set.of(
            "match.weight.semantic",
            "match.weight.skill",
            "match.weight.experience",
            "match.weight.education",
            "match.weight.city",
            "match.weight.salary",
            "ai.mock_failure",
            "ai.provider",
            "sync.auto_enabled",
            "sync.sources"
    );

    private final SysUserMapper sysUserMapper;
    private final JobMapper jobMapper;
    private final ResumeMapper resumeMapper;
    private final SkillDictMapper skillDictMapper;
    private final ResumeParseTaskMapper parseTaskMapper;
    private final SysConfigMapper sysConfigMapper;
    private final StringRedisTemplate redisTemplate;

    public Map<String, Object> getOverview() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userCount", sysUserMapper.selectCount(null));
        map.put("studentCount", sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, "STUDENT")));
        map.put("hrCount", sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, "HR")));
        map.put("jobCount", jobMapper.selectCount(null));
        map.put("publishedJobCount", jobMapper.selectCount(new LambdaQueryWrapper<Job>().eq(Job::getStatus, "PUBLISHED")));
        map.put("pendingJobCount", jobMapper.selectCount(new LambdaQueryWrapper<Job>().eq(Job::getStatus, "PENDING_REVIEW")));
        map.put("resumeCount", resumeMapper.selectCount(null));
        map.put("skillCount", skillDictMapper.selectCount(null));
        map.put("parseTaskCount", parseTaskMapper.selectCount(null));
        return map;
    }

    public List<SysUser> listUsers() {
        return sysUserMapper.selectList(new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId));
    }

    public void updateUserStatus(Long userId, Integer status) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) throw new BusinessException(404, "用户不存在");
        if ("ADMIN".equals(user.getRole())) throw new BusinessException(400, "不能禁用管理员账号");
        int newStatus = (status != null && status == 1) ? 1 : 0;
        user.setStatus(newStatus);
        sysUserMapper.updateById(user);

        // Immediately propagate enable/disable to Redis so existing JWTs are revoked without waiting 72h
        try {
            String disabledKey = JwtAuthFilter.USER_DISABLED_KEY_PREFIX + userId;
            String activeKey = JwtAuthFilter.USER_ACTIVE_KEY_PREFIX + userId;
            if (newStatus == 0) {
                redisTemplate.opsForValue().set(disabledKey, "1", Duration.ofHours(72));
                redisTemplate.delete(activeKey);
            } else {
                redisTemplate.delete(disabledKey);
                redisTemplate.opsForValue().set(activeKey, "1", Duration.ofMinutes(5));
            }
        } catch (Exception ignored) {}
    }

    public List<Job> listAllJobs(String status) {
        LambdaQueryWrapper<Job> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(Job::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        qw.orderByDesc(Job::getUpdatedAt);
        return jobMapper.selectList(qw);
    }

    public void reviewJob(Long jobId, boolean approved, String reason) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "岗位不存在");
        if (approved) {
            job.setStatus("PUBLISHED");
            job.setRejectReason("");
            job.setPublishedAt(LocalDateTime.now());
        } else {
            job.setStatus("REJECTED");
            job.setRejectReason(reason == null || reason.isBlank() ? "未通过平台审核" : reason.trim());
        }
        jobMapper.updateById(job);
        evictMatchCaches();
    }

    public List<ResumeParseTask> listRecentTasks() {
        return parseTaskMapper.selectList(
                new LambdaQueryWrapper<ResumeParseTask>()
                        .select(ResumeParseTask::getId, ResumeParseTask::getUserId, ResumeParseTask::getResumeId,
                                ResumeParseTask::getOriginalFilename, ResumeParseTask::getFileType, ResumeParseTask::getFileSize,
                                ResumeParseTask::getStatus, ResumeParseTask::getProgress, ResumeParseTask::getUsedOcr,
                                ResumeParseTask::getOcrConfidence, ResumeParseTask::getModelUsed, ResumeParseTask::getDurationMs,
                                ResumeParseTask::getRetryCount, ResumeParseTask::getErrorMessage, ResumeParseTask::getCreatedAt)
                        .orderByDesc(ResumeParseTask::getCreatedAt)
                        .last("LIMIT 100")
        );
    }

    public List<SysConfig> listConfigs() {
        return sysConfigMapper.selectList(null);
    }

    public void updateConfig(String key, String value) {
        if (key == null || !ALLOWED_CONFIG_KEYS.contains(key.trim())) {
            throw new BusinessException(400, "不允许修改的配置项: " + key);
        }
        String k = key.trim();
        String v = value == null ? "" : value.trim();

        // Strict finite numeric validation for 6D match weights (prevents Infinity/NaN DoS)
        if (k.startsWith("match.weight.")) {
            double num;
            try {
                num = Double.parseDouble(v);
            } catch (NumberFormatException e) {
                throw new BusinessException(400, "权重配置必须为合法数字: " + k);
            }
            if (!Double.isFinite(num) || num < 0.0 || num > 10.0) {
                throw new BusinessException(400, "权重值必须在 0 ~ 10 的有限数值范围内: " + k);
            }
        } else if ("ai.mock_failure".equals(k) || "sync.auto_enabled".equals(k)) {
            if (!"true".equalsIgnoreCase(v) && !"false".equalsIgnoreCase(v)) {
                throw new BusinessException(400, "开关配置仅支持 true 或 false: " + k);
            }
            v = v.toLowerCase(Locale.ROOT);
        } else if ("ai.provider".equals(k)) {
            if (!"deepseek".equalsIgnoreCase(v) && !"ollama".equalsIgnoreCase(v)) {
                throw new BusinessException(400, "AI 主模型路由仅支持 deepseek 或 ollama");
            }
            v = v.toLowerCase(Locale.ROOT);
        }

        SysConfig cfg = sysConfigMapper.selectById(k);
        if (cfg == null) {
            cfg = new SysConfig();
            cfg.setConfigKey(k);
            cfg.setConfigValue(v);
            sysConfigMapper.insert(cfg);
        } else {
            cfg.setConfigValue(v);
            sysConfigMapper.updateById(cfg);
        }
        if (k.startsWith("match.weight.") || "ai.mock_failure".equals(k)) {
            evictMatchCaches();
        }
    }

    private void evictMatchCaches() {
        try {
            redisTemplate.opsForValue().increment(JobProfileService.MATCH_CATALOG_VER_KEY);
        } catch (Exception ignored) {}
    }

    public boolean isMockAiFailure() {
        SysConfig cfg = sysConfigMapper.selectById("ai.mock_failure");
        return cfg != null && "true".equalsIgnoreCase(cfg.getConfigValue());
    }

    public String getConfigValue(String key, String defaultVal) {
        SysConfig cfg = sysConfigMapper.selectById(key);
        return (cfg == null || cfg.getConfigValue() == null || cfg.getConfigValue().isBlank())
                ? defaultVal : cfg.getConfigValue().trim();
    }
}
