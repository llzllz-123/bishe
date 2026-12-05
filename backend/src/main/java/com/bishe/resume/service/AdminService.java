package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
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

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminService {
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
        List<SysUser> users = sysUserMapper.selectList(new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId));
        users.forEach(u -> u.setPasswordHash(null));
        return users;
    }

    public void updateUserStatus(Long userId, Integer status) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) throw new BusinessException(404, "用户不存在");
        if ("ADMIN".equals(user.getRole())) throw new BusinessException(400, "不能禁用管理员账号");
        user.setStatus(status != null && status == 1 ? 1 : 0);
        sysUserMapper.updateById(user);
    }

    public List<Job> listAllJobs(String status) {
        LambdaQueryWrapper<Job> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(Job::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        qw.orderByDesc(Job::getUpdatedAt);
        List<Job> list = jobMapper.selectList(qw);
        list.forEach(j -> j.setEmbeddingJson(null));
        return list;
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
            job.setRejectReason(reason == null ? "未通过平台审核" : reason.trim());
        }
        jobMapper.updateById(job);
        evictMatchCaches();
    }

    public List<ResumeParseTask> listRecentTasks() {
        List<ResumeParseTask> list = parseTaskMapper.selectList(
                new LambdaQueryWrapper<ResumeParseTask>().orderByDesc(ResumeParseTask::getCreatedAt).last("LIMIT 50")
        );
        // Never leak raw text in admin monitoring list (privacy rule)
        list.forEach(t -> {
            t.setRawText(null);
            t.setDesensitizeMapJson(null);
        });
        return list;
    }

    public List<SysConfig> listConfigs() {
        return sysConfigMapper.selectList(null);
    }

    public void updateConfig(String key, String value) {
        SysConfig cfg = sysConfigMapper.selectById(key);
        if (cfg == null) {
            cfg = new SysConfig();
            cfg.setConfigKey(key);
            cfg.setConfigValue(value);
            sysConfigMapper.insert(cfg);
        } else {
            cfg.setConfigValue(value);
            sysConfigMapper.updateById(cfg);
        }
        // Immediately evict recommendation caches when weights or AI degradation flag change
        if (key != null && (key.startsWith("match.weight.") || "ai.mock_failure".equals(key))) {
            evictMatchCaches();
        }
    }

    private void evictMatchCaches() {
        try {
            Set<String> keys = redisTemplate.keys(JobProfileService.MATCH_REC_CACHE_PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (Exception ignored) {}
    }

    public boolean isMockAiFailure() {
        SysConfig cfg = sysConfigMapper.selectById("ai.mock_failure");
        return cfg != null && "true".equalsIgnoreCase(cfg.getConfigValue());
    }
}
