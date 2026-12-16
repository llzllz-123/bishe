package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Aggregates platform KPIs and 4 ECharts visualization datasets for the Admin Analytics Dashboard.
 */
@Service
@RequiredArgsConstructor
public class AdminAnalyticsService {
    private final SysUserMapper sysUserMapper;
    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final ResumeMapper resumeMapper;
    private final SkillDictMapper skillDictMapper;
    private final ResumeParseTaskMapper parseTaskMapper;
    private final JobApplicationMapper applicationMapper;
    private final UserJobBehaviorMapper behaviorMapper;

    public Map<String, Object> getDashboardAnalytics() {
        List<Job> publishedJobs = jobMapper.selectList(
                new LambdaQueryWrapper<Job>()
                        .select(Job::getId, Job::getCategoryGroup, Job::getCategory, Job::getCity, Job::getSourcePlatform, Job::getViewCount, Job::getApplyCount)
                        .eq(Job::getStatus, "PUBLISHED"));
        List<JobSkill> allJobSkills = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>()
                        .select(JobSkill::getJobId, JobSkill::getNormalizedName, JobSkill::getRequirementType));
        List<ResumeParseTask> tasks = parseTaskMapper.selectList(
                new LambdaQueryWrapper<ResumeParseTask>()
                        .select(ResumeParseTask::getId, ResumeParseTask::getFileType, ResumeParseTask::getStatus,
                                ResumeParseTask::getUsedOcr, ResumeParseTask::getDurationMs, ResumeParseTask::getModelUsed));
        List<JobApplication> apps = applicationMapper.selectList(
                new LambdaQueryWrapper<JobApplication>()
                        .select(JobApplication::getId, JobApplication::getStatus));
        List<UserJobBehavior> behaviors = behaviorMapper.selectList(
                new LambdaQueryWrapper<UserJobBehavior>()
                        .select(UserJobBehavior::getId, UserJobBehavior::getAction));

        long totalUsers = sysUserMapper.selectCount(null);
        long totalResumes = resumeMapper.selectCount(null);
        long totalSkills = skillDictMapper.selectCount(null);
        long onlineJobs = publishedJobs.stream()
                .filter(j -> j.getSourcePlatform() != null && !"LOCAL".equalsIgnoreCase(j.getSourcePlatform()))
                .count();

        // 1. Industry distribution (LOCAL vs ONLINE)
        Map<String, long[]> indMap = new LinkedHashMap<>();
        for (Job j : publishedJobs) {
            String g = (j.getCategoryGroup() == null || j.getCategoryGroup().isBlank()) ? "互联网与IT技术" : j.getCategoryGroup();
            long[] pair = indMap.computeIfAbsent(g, k -> new long[2]);
            if (j.getSourcePlatform() == null || "LOCAL".equalsIgnoreCase(j.getSourcePlatform())) {
                pair[0]++;
            } else {
                pair[1]++;
            }
        }
        List<Map<String, Object>> industryDist = indMap.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue()[0] + b.getValue()[1], a.getValue()[0] + a.getValue()[1]))
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("categoryGroup", e.getKey());
                    m.put("localCount", e.getValue()[0]);
                    m.put("onlineCount", e.getValue()[1]);
                    m.put("totalCount", e.getValue()[0] + e.getValue()[1]);
                    return m;
                }).toList();

        // 2. Top 12 In-Demand Standard Skills across published jobs
        Set<Long> pubJobIds = publishedJobs.stream().map(Job::getId).collect(Collectors.toSet());
        Map<String, long[]> skillCountMap = new HashMap<>();
        for (JobSkill js : allJobSkills) {
            if (!pubJobIds.contains(js.getJobId()) || js.getNormalizedName() == null || js.getNormalizedName().isBlank()) continue;
            long[] arr = skillCountMap.computeIfAbsent(js.getNormalizedName(), k -> new long[2]);
            if ("REQUIRED".equalsIgnoreCase(js.getRequirementType())) arr[0]++;
            else arr[1]++;
        }
        List<Map<String, Object>> topSkills = skillCountMap.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue()[0] + b.getValue()[1], a.getValue()[0] + a.getValue()[1]))
                .limit(12)
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", e.getKey());
                    m.put("requiredCount", e.getValue()[0]);
                    m.put("preferredCount", e.getValue()[1]);
                    m.put("totalCount", e.getValue()[0] + e.getValue()[1]);
                    return m;
                }).toList();

        // 3. AI Parse Task Monitoring Stats
        Map<String, Long> byFileType = new LinkedHashMap<>();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        long ocrCount = 0;
        long successCount = 0;
        List<Long> durations = new ArrayList<>();
        for (ResumeParseTask t : tasks) {
            String ft = t.getFileType() == null ? "OTHER" : t.getFileType();
            byFileType.merge(ft, 1L, Long::sum);
            String st = t.getStatus() == null ? "UNKNOWN" : t.getStatus();
            byStatus.merge(st, 1L, Long::sum);
            if (t.getUsedOcr() != null && t.getUsedOcr() == 1) ocrCount++;
            if ("WAITING_CONFIRM".equals(st) || "COMPLETED".equals(st)) successCount++;
            if (t.getDurationMs() != null && t.getDurationMs() > 0) durations.add(t.getDurationMs());
        }
        Collections.sort(durations);
        long avgDuration = durations.isEmpty() ? 0 : Math.round(durations.stream().mapToLong(Long::longValue).average().orElse(0));
        long p95Duration = durations.isEmpty() ? 0 : durations.get(Math.min(durations.size() - 1, (int) Math.ceil(durations.size() * 0.95) - 1));
        double successRate = tasks.isEmpty() ? 100.0 : round1(successCount * 100.0 / tasks.size());
        double ocrRatio = tasks.isEmpty() ? 0.0 : round1(ocrCount * 100.0 / tasks.size());

        Map<String, Object> parseMonitor = new LinkedHashMap<>();
        parseMonitor.put("totalTasks", tasks.size());
        parseMonitor.put("successCount", successCount);
        parseMonitor.put("successRate", successRate);
        parseMonitor.put("ocrCount", ocrCount);
        parseMonitor.put("ocrRatio", ocrRatio);
        parseMonitor.put("avgDurationMs", avgDuration);
        parseMonitor.put("p95DurationMs", p95Duration);
        parseMonitor.put("fileTypeDistribution", byFileType.entrySet().stream()
                .map(e -> Map.<String, Object>of("name", e.getKey(), "value", e.getValue())).toList());
        parseMonitor.put("statusDistribution", byStatus.entrySet().stream()
                .map(e -> Map.<String, Object>of("name", translateTaskStatus(e.getKey()), "value", e.getValue())).toList());

        // 4. Recruitment Conversion Funnel (100% authentic database metrics — no fabricated floors)
        long viewBehaviorCount = behaviors.stream().filter(b -> "VIEW".equals(b.getAction())).count();
        long sumJobViews = publishedJobs.stream().mapToLong(j -> j.getViewCount() == null ? 0 : j.getViewCount()).sum();
        long totalViews = Math.max(viewBehaviorCount, sumJobViews);
        long favCount = behaviors.stream().filter(b -> "FAVORITE".equals(b.getAction())).count();
        long totalApps = apps.size();
        long screenedPlus = apps.stream().filter(a -> List.of("SCREENED", "INTERVIEW", "OFFER").contains(a.getStatus())).count();
        long interviewPlus = apps.stream().filter(a -> List.of("INTERVIEW", "OFFER").contains(a.getStatus())).count();
        long offerCount = apps.stream().filter(a -> "OFFER".equals(a.getStatus())).count();

        List<Map<String, Object>> funnel = List.of(
                Map.of("name", "职位浏览", "value", totalViews),
                Map.of("name", "收藏意向", "value", favCount),
                Map.of("name", "投递简历", "value", totalApps),
                Map.of("name", "初筛通过", "value", screenedPlus),
                Map.of("name", "邀请面试", "value", interviewPlus),
                Map.of("name", "录用 Offer", "value", offerCount)
        );

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("userCount", totalUsers);
        kpis.put("publishedJobCount", publishedJobs.size());
        kpis.put("onlineSyncedJobCount", onlineJobs);
        kpis.put("resumeCount", totalResumes);
        kpis.put("skillCount", totalSkills);
        kpis.put("parseTaskCount", tasks.size());
        kpis.put("parseSuccessRate", successRate);
        kpis.put("applicationCount", totalApps);
        kpis.put("interviewCount", interviewPlus);
        kpis.put("offerCount", offerCount);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("kpis", kpis);
        resp.put("industryDistribution", industryDist);
        resp.put("topDemandSkills", topSkills);
        resp.put("parseMonitor", parseMonitor);
        resp.put("conversionFunnel", funnel);
        return resp;
    }

    private String translateTaskStatus(String st) {
        return switch (st) {
            case "WAITING_CONFIRM" -> "待人工校对";
            case "COMPLETED" -> "已入库完成";
            case "FAILED" -> "解析失败";
            case "AI_PARSING" -> "AI抽取中";
            case "OCR_RUNNING" -> "OCR识别中";
            default -> st;
        };
    }

    private double round1(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
