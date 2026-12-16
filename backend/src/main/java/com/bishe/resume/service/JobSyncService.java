package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Compliant Live Online Job Sync Engine:
 * Fetches real-time public jobs from open, documented, non-gated recruitment JSON APIs
 * (V2EX 酷工作 Chinese live postings, Remotive full-industry API, Jobicy full-industry API),
 * cleans & normalizes into the 15x85 full-industry taxonomy, deduplicates by (source_platform, external_id),
 * normalizes skills, generates Ollama bge-m3 semantic vectors, and evicts stale recommendation caches.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobSyncService {
    private static final String USER_AGENT = "ResumeMatchGraduationProject/1.0 (Academic Open-API Client)";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final CompanyMapper companyMapper;
    private final ResumeMapper resumeMapper;
    private final ResumeSkillMapper resumeSkillMapper;
    private final JobSyncLogMapper syncLogMapper;
    private final SysConfigMapper sysConfigMapper;

    private final JobCategoryService jobCategoryService;
    private final SkillNormalizationService skillNormalizationService;
    private final JobProfileService jobProfileService;
    private final AdminService adminService;
    private final StringRedisTemplate redisTemplate;

    private static final String SYNC_COOLDOWN_PREFIX = "sync:cooldown:user:";
    private static final Duration SYNC_COOLDOWN_TTL = Duration.ofSeconds(60);

    @Data
    private static class RawExternalJob {
        private String sourcePlatform;
        private String externalId;
        private String sourceUrl;
        private String title;
        private String companyName;
        private String companyIndustry;
        private String city;
        private String jobType;
        private int salaryMin;
        private int salaryMax;
        private int salaryMonths = 13;
        private int degreeLevel = 2;
        private int expMinYears = 0;
        private int expMaxYears = 3;
        private String expLabel = "经验不限/校招可投";
        private String categoryHint;
        private String description;
        private String requirements;
        private List<String> rawSkills = new ArrayList<>();
        private List<String> welfareTags = new ArrayList<>();
    }

    /**
     * Scheduled background full-industry incremental sync (every 6 hours when enabled in sys_config).
     */
    @Scheduled(fixedDelayString = "${app.sync.interval-ms:21600000}", initialDelayString = "${app.sync.initial-delay-ms:300000}")
    public void scheduledAutoSync() {
        SysConfig cfg = sysConfigMapper.selectById("sync.auto_enabled");
        if (cfg != null && !"true".equalsIgnoreCase(cfg.getConfigValue())) {
            return;
        }
        String srcCfg = adminService.getConfigValue("sync.sources", "V2EX,REMOTIVE,JOBICY");
        List<String> sources = Arrays.stream(srcCfg.split("[,，\\s]+"))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .filter(s -> List.of("V2EX", "REMOTIVE", "JOBICY").contains(s))
                .distinct()
                .toList();
        if (sources.isEmpty()) {
            sources = List.of("V2EX", "REMOTIVE", "JOBICY");
        }
        log.info("Running scheduled full-industry open job sync (sources={})...", sources);
        try {
            syncInternal("SCHEDULED", "", "", sources, 4);
        } catch (Exception e) {
            log.warn("Scheduled job sync finished with warning: {}", e.getMessage());
        }
    }

    /**
     * Student resume-driven live online job discovery:
     * derives bilingual queries from the student's resume intent & skills, syncs fresh jobs from open APIs,
     * vectorizes them with bge-m3, and immediately refreshes the recommendation pool.
     */
    public Map<String, Object> syncByResumeIntent(Long resumeId, CurrentUser user) {
        Resume resume;
        if (resumeId != null) {
            resume = resumeMapper.selectById(resumeId);
        } else {
            List<Resume> mine = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                    .eq(Resume::getUserId, user.getUserId())
                    .orderByDesc(Resume::getIsDefault)
                    .orderByDesc(Resume::getUpdatedAt));
            resume = mine.isEmpty() ? null : mine.get(0);
        }
        if (resume == null) {
            throw new BusinessException(400, "未找到可用简历，请先上传或创建简历后再触发联网岗位发现");
        }
        if (!"ADMIN".equals(user.getRole()) && !Objects.equals(resume.getUserId(), user.getUserId())) {
            throw new BusinessException(403, "无权操作他人简历");
        }

        // Per-user 60s cooldown prevents repeated outbound API hammering by students
        if (!"ADMIN".equals(user.getRole())) {
            String cdKey = SYNC_COOLDOWN_PREFIX + user.getUserId();
            try {
                Boolean acquired = redisTemplate.opsForValue().setIfAbsent(cdKey, "1", SYNC_COOLDOWN_TTL);
                if (Boolean.FALSE.equals(acquired)) {
                    throw new BusinessException(429, "联网岗位发现冷却中，请 60 秒后再试");
                }
            } catch (BusinessException be) {
                throw be;
            } catch (Exception ignored) {}
        }

        List<ResumeSkill> skills = resumeSkillMapper.selectList(
                new LambdaQueryWrapper<ResumeSkill>().eq(ResumeSkill::getResumeId, resume.getId()));
        String topSkillStr = skills.stream().map(ResumeSkill::getNormalizedName).limit(4).collect(Collectors.joining(" "));
        String intentCorpus = (nvl(resume.getExpectedPosition()) + " " + topSkillStr + " " + nvl(resume.getProfileSummary())).trim();
        String[] inferredCat = jobCategoryService.resolveCategoryPair(null, null, intentCorpus);
        String queryKeyword = !nvl(resume.getExpectedPosition()).isBlank()
                ? resume.getExpectedPosition().trim()
                : inferredCat[1];

        Map<String, Object> res = syncInternal(
                "RESUME_INTENT",
                queryKeyword,
                inferredCat[0],
                List.of("V2EX", "REMOTIVE", "JOBICY"),
                5
        );
        res.put("resumeId", resume.getId());
        res.put("inferredCategoryGroup", inferredCat[0]);
        res.put("inferredCategory", inferredCat[1]);
        return res;
    }

    /**
     * Admin / HR one-click manual live sync across selected sources & industry/keyword.
     */
    public Map<String, Object> syncManual(String keyword, String categoryGroup, List<String> sources, Integer limitPerSource) {
        List<String> effectiveSources = (sources == null || sources.isEmpty())
                ? List.of("V2EX", "REMOTIVE", "JOBICY")
                : sources.stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).filter(s -> !s.isBlank()).toList();
        int limit = limitPerSource == null ? 5 : Math.max(1, Math.min(limitPerSource, 12));
        return syncInternal("ADMIN_MANUAL", nvl(keyword), nvl(categoryGroup), effectiveSources, limit);
    }

    public Map<String, Object> getSyncOverviewAndLogs() {
        List<JobSyncLog> logs = syncLogMapper.selectList(
                new LambdaQueryWrapper<JobSyncLog>().orderByDesc(JobSyncLog::getCreatedAt).last("LIMIT 30"));
        List<Job> published = jobMapper.selectList(
                new LambdaQueryWrapper<Job>()
                        .select(Job::getId, Job::getSourcePlatform, Job::getSyncedAt)
                        .eq(Job::getStatus, "PUBLISHED"));

        Map<String, Long> bySource = new LinkedHashMap<>();
        bySource.put("LOCAL", 0L);
        bySource.put("V2EX", 0L);
        bySource.put("REMOTIVE", 0L);
        bySource.put("JOBICY", 0L);
        long onlineTotal = 0;
        for (Job j : published) {
            String sp = (j.getSourcePlatform() == null || j.getSourcePlatform().isBlank()) ? "LOCAL" : j.getSourcePlatform();
            bySource.merge(sp, 1L, Long::sum);
            if (!"LOCAL".equalsIgnoreCase(sp)) onlineTotal++;
        }

        SysConfig autoCfg = sysConfigMapper.selectById("sync.auto_enabled");
        boolean autoEnabled = autoCfg == null || "true".equalsIgnoreCase(autoCfg.getConfigValue());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("autoSyncEnabled", autoEnabled);
        resp.put("totalPublishedJobs", published.size());
        resp.put("onlineSyncedJobs", onlineTotal);
        resp.put("sourceCounts", bySource);
        resp.put("logs", logs);
        return resp;
    }

    private Map<String, Object> syncInternal(
            String triggerType,
            String keyword,
            String categoryGroup,
            List<String> sources,
            int limitPerSource) {
        long start = System.currentTimeMillis();
        String englishQuery = jobCategoryService.toEnglishSearchQuery(
                (keyword == null || keyword.isBlank()) ? categoryGroup : (keyword + " " + categoryGroup));

        List<RawExternalJob> fetched = new ArrayList<>();
        List<String> activeSources = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (String src : sources) {
            try {
                List<RawExternalJob> batch = switch (src) {
                    case "V2EX" -> fetchV2exJobs(keyword, limitPerSource);
                    case "REMOTIVE" -> fetchRemotiveJobs(englishQuery, limitPerSource);
                    case "JOBICY" -> fetchJobicyJobs(englishQuery, limitPerSource);
                    default -> List.of();
                };
                if (!batch.isEmpty()) {
                    fetched.addAll(batch);
                    activeSources.add(src);
                }
            } catch (Exception e) {
                log.warn("Open job source {} fetch failed: {}", src, e.getMessage());
                errors.add(src + ": " + e.getMessage());
            }
        }

        int inserted = 0;
        int updated = 0;
        int skipped = 0;
        List<Map<String, Object>> syncedSummaries = new ArrayList<>();
        boolean mockFailure = adminService.isMockAiFailure();

        for (RawExternalJob raw : fetched) {
            try {
                UpsertOutcome out = upsertExternalJob(raw, categoryGroup, mockFailure);
                if ("INSERTED".equals(out.action)) inserted++;
                else if ("UPDATED".equals(out.action)) updated++;
                else skipped++;

                if (!"SKIPPED".equals(out.action) && out.job != null) {
                    Map<String, Object> sum = new LinkedHashMap<>();
                    sum.put("jobId", out.job.getId());
                    sum.put("title", out.job.getTitle());
                    sum.put("categoryGroup", out.job.getCategoryGroup());
                    sum.put("category", out.job.getCategory());
                    sum.put("city", out.job.getCity());
                    sum.put("sourcePlatform", out.job.getSourcePlatform());
                    sum.put("sourceUrl", out.job.getSourceUrl());
                    sum.put("action", out.action);
                    syncedSummaries.add(sum);
                }
            } catch (Exception e) {
                log.warn("Failed to upsert synced job {}:{}: {}", raw.getSourcePlatform(), raw.getExternalId(), e.getMessage());
                skipped++;
            }
        }

        if (inserted > 0 || updated > 0) {
            jobProfileService.evictAllMatchCaches();
        }

        long elapsed = System.currentTimeMillis() - start;
        String status = fetched.isEmpty() && !errors.isEmpty() ? "FAILED"
                : (!errors.isEmpty() ? "PARTIAL" : "SUCCESS");
        String msg = String.format("抓取 %d 条，新增 %d 条，更新 %d 条，去重跳过 %d 条%s",
                fetched.size(), inserted, updated, skipped,
                errors.isEmpty() ? "" : "（部分源异常：" + String.join("; ", errors) + "）");

        JobSyncLog logRow = new JobSyncLog();
        logRow.setTriggerType(triggerType);
        logRow.setSourcePlatform(String.join(",", sources));
        logRow.setQueryKeyword(keyword == null || keyword.isBlank() ? englishQuery : keyword);
        logRow.setCategoryGroup(nvl(categoryGroup));
        logRow.setFetchedCount(fetched.size());
        logRow.setInsertedCount(inserted);
        logRow.setUpdatedCount(updated);
        logRow.setSkippedCount(skipped);
        logRow.setStatus(status);
        logRow.setDurationMs(elapsed);
        logRow.setMessage(msg.length() > 500 ? msg.substring(0, 500) : msg);
        syncLogMapper.insert(logRow);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("syncLogId", logRow.getId());
        result.put("triggerType", triggerType);
        result.put("queryKeyword", keyword);
        result.put("englishQuery", englishQuery);
        result.put("sourcesUsed", activeSources);
        result.put("fetchedCount", fetched.size());
        result.put("insertedCount", inserted);
        result.put("updatedCount", updated);
        result.put("skippedCount", skipped);
        result.put("status", status);
        result.put("message", msg);
        result.put("elapsedMs", elapsed);
        result.put("syncedJobs", syncedSummaries);
        return result;
    }

    /**
     * Source 1: V2EX 酷工作 Public JSON API (Real-time Chinese recruitment posts).
     */
    private List<RawExternalJob> fetchV2exJobs(String keyword, int limit) throws Exception {
        String body = httpGet("https://www.v2ex.com/api/topics/show.json?node_name=jobs");
        JsonNode arr = JsonUtil.mapper().readTree(body);
        if (!arr.isArray()) return List.of();

        List<RawExternalJob> out = new ArrayList<>();
        String kwLower = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);

        List<JsonNode> candidates = new ArrayList<>();
        for (JsonNode node : arr) {
            String title = cleanSingleLine(node.path("title").asText(""));
            String content = node.path("content").asText("");
            if (title.length() < 4 || content.length() < 40) continue;
            // Filter out personal job-seeking posts rather than company hiring posts
            if (title.contains("求职") || title.contains("求捞") || title.startsWith("找工作")) continue;
            candidates.add(node);
        }

        // Prioritize posts matching keyword if provided
        if (!kwLower.isBlank()) {
            String[] kwParts = kwLower.split("[\\s/、,，]+");
            candidates.sort((a, b) -> {
                int sa = keywordMatchScore(a.path("title").asText("") + " " + a.path("content").asText(""), kwParts);
                int sb = keywordMatchScore(b.path("title").asText("") + " " + b.path("content").asText(""), kwParts);
                return Integer.compare(sb, sa);
            });
        }

        for (JsonNode node : candidates) {
            if (out.size() >= limit) break;
            String id = node.path("id").asText("");
            String rawTitle = cleanSingleLine(node.path("title").asText(""));
            String content = node.path("content").asText("").trim();
            String url = node.path("url").asText("https://www.v2ex.com/t/" + id);

            RawExternalJob job = new RawExternalJob();
            job.setSourcePlatform("V2EX");
            job.setExternalId(id);
            job.setSourceUrl(url);
            job.setTitle(rawTitle.length() > 80 ? rawTitle.substring(0, 80) : rawTitle);
            job.setCompanyName(extractV2exCompany(rawTitle, content));
            job.setCompanyIndustry("互联网/科技与全行业");
            job.setCity(inferChineseCity(rawTitle + " " + content));
            job.setJobType(rawTitle.contains("实习") || content.contains("实习生") ? "INTERN"
                    : (rawTitle.contains("校招") || rawTitle.contains("应届") ? "CAMPUS" : "FULLTIME"));

            int[] sal = parseChineseSalary(rawTitle + "\n" + content);
            job.setSalaryMin(sal[0]);
            job.setSalaryMax(sal[1]);
            job.setSalaryMonths(content.contains("16薪") ? 16 : (content.contains("15薪") ? 15 : (content.contains("14薪") ? 14 : 13)));
            job.setDegreeLevel(content.contains("硕士") ? 3 : (content.contains("大专") ? 1 : 2));
            job.setExpMinYears(job.getJobType().equals("FULLTIME") ? 1 : 0);
            job.setExpMaxYears(job.getJobType().equals("FULLTIME") ? 5 : 2);
            job.setExpLabel(job.getJobType().equals("INTERN") ? "在校生/实习"
                    : (job.getJobType().equals("CAMPUS") ? "应届生/校招" : "1-5年"));

            String clipped = content.length() > 1800 ? content.substring(0, 1800) + "..." : content;
            int reqIdx = Math.max(clipped.indexOf("任职要求"), Math.max(clipped.indexOf("岗位要求"), clipped.indexOf("职位要求")));
            if (reqIdx > 20) {
                job.setDescription(clipped.substring(0, reqIdx).trim());
                job.setRequirements(clipped.substring(reqIdx).trim());
            } else {
                job.setDescription(clipped);
                job.setRequirements("详见上方岗位原文要求（来源于 V2EX 酷工作实时招聘）。");
            }

            List<String> welfares = new ArrayList<>();
            welfares.add("V2EX实时同步");
            if (rawTitle.contains("远程") || content.contains("远程")) welfares.add("支持远程");
            if (content.contains("双休")) welfares.add("周末双休");
            if (content.contains("五险一金") || content.contains("六险一金")) welfares.add("五险一金");
            job.setWelfareTags(welfares);
            out.add(job);
        }
        return out;
    }

    /**
     * Source 2: Remotive Official Open Public Full-Industry Jobs API.
     */
    private List<RawExternalJob> fetchRemotiveJobs(String englishQuery, int limit) throws Exception {
        String encoded = URLEncoder.encode(englishQuery == null ? "" : englishQuery.trim(), StandardCharsets.UTF_8);
        String url = "https://remotive.com/api/remote-jobs?limit=" + Math.max(limit * 2, 10)
                + (encoded.isEmpty() ? "" : "&search=" + encoded);
        String body = httpGet(url);
        JsonNode root = JsonUtil.mapper().readTree(body);
        JsonNode jobsNode = root.path("jobs");
        if (!jobsNode.isArray() || jobsNode.isEmpty()) {
            // Fallback without search query so we still pull latest multi-industry live jobs
            body = httpGet("https://remotive.com/api/remote-jobs?limit=" + limit);
            jobsNode = JsonUtil.mapper().readTree(body).path("jobs");
        }
        if (!jobsNode.isArray()) return List.of();

        List<RawExternalJob> out = new ArrayList<>();
        for (JsonNode n : jobsNode) {
            if (out.size() >= limit) break;
            String id = n.path("id").asText("");
            String rawTitle = cleanSingleLine(n.path("title").asText(""));
            if (id.isBlank() || rawTitle.isBlank()) continue;

            RawExternalJob job = new RawExternalJob();
            job.setSourcePlatform("REMOTIVE");
            job.setExternalId(id);
            job.setSourceUrl(n.path("url").asText("https://remotive.com"));
            job.setCompanyName(cleanSingleLine(n.path("company_name").asText("Remotive 认证企业")));
            String cat = n.path("category").asText("");
            job.setCategoryHint(cat);
            job.setCompanyIndustry(cat.isBlank() ? "全行业/远程协作" : cat);
            job.setTitle(rawTitle);
            job.setCity("远程");
            String jt = n.path("job_type").asText("").toLowerCase(Locale.ROOT);
            job.setJobType(jt.contains("intern") ? "INTERN" : "FULLTIME");

            int[] sal = parseInternationalSalary(n.path("salary").asText(""));
            job.setSalaryMin(sal[0]);
            job.setSalaryMax(sal[1]);
            job.setSalaryMonths(12);
            job.setDegreeLevel(2);
            job.setExpMinYears(rawTitle.toLowerCase(Locale.ROOT).contains("senior") ? 3 : 0);
            job.setExpMaxYears(rawTitle.toLowerCase(Locale.ROOT).contains("senior") ? 6 : 3);
            job.setExpLabel(job.getExpMinYears() == 0 ? "经验不限/远程" : "3年以上/远程");

            String plainDesc = stripHtml(n.path("description").asText(""));
            if (plainDesc.length() > 1600) plainDesc = plainDesc.substring(0, 1600) + "...";
            String loc = n.path("candidate_required_location").asText("Worldwide");
            job.setDescription("【Remotive 公开招聘源 · 支持远程（" + loc + "）】\n" + plainDesc);
            job.setRequirements("【岗位领域】" + cat + "\n【薪酬标注】" + nvl(n.path("salary").asText("面议"))
                    + "\n【来源原文】" + job.getSourceUrl());

            if (n.path("tags").isArray()) {
                for (JsonNode t : n.path("tags")) {
                    String tag = t.asText("").trim();
                    if (!tag.isBlank() && tag.length() <= 30) job.getRawSkills().add(tag);
                }
            }
            job.setWelfareTags(List.of("Remotive实时同步", "全远程办公", "弹性工作"));
            out.add(job);
        }
        return out;
    }

    /**
     * Source 3: Jobicy Official Open Public Full-Industry Jobs API.
     */
    private List<RawExternalJob> fetchJobicyJobs(String englishQuery, int limit) throws Exception {
        String firstToken = (englishQuery == null || englishQuery.isBlank())
                ? ""
                : englishQuery.trim().split("\\s+")[0];
        String url = "https://jobicy.com/api/v2/remote-jobs?count=" + limit
                + (firstToken.isBlank() ? "" : "&tag=" + URLEncoder.encode(firstToken, StandardCharsets.UTF_8));
        String body = httpGet(url);
        JsonNode jobsNode = JsonUtil.mapper().readTree(body).path("jobs");
        if (!jobsNode.isArray() || jobsNode.isEmpty()) {
            body = httpGet("https://jobicy.com/api/v2/remote-jobs?count=" + limit);
            jobsNode = JsonUtil.mapper().readTree(body).path("jobs");
        }
        if (!jobsNode.isArray()) return List.of();

        List<RawExternalJob> out = new ArrayList<>();
        for (JsonNode n : jobsNode) {
            if (out.size() >= limit) break;
            String id = n.path("id").asText("");
            String rawTitle = cleanSingleLine(n.path("jobTitle").asText(""));
            if (id.isBlank() || rawTitle.isBlank()) continue;

            RawExternalJob job = new RawExternalJob();
            job.setSourcePlatform("JOBICY");
            job.setExternalId(id);
            job.setSourceUrl(n.path("url").asText("https://jobicy.com"));
            job.setCompanyName(cleanSingleLine(n.path("companyName").asText("Jobicy 认证企业")));

            List<String> industries = new ArrayList<>();
            if (n.path("jobIndustry").isArray()) {
                for (JsonNode ind : n.path("jobIndustry")) industries.add(ind.asText(""));
            }
            String indStr = String.join(" / ", industries);
            job.setCategoryHint(indStr);
            job.setCompanyIndustry(indStr.isBlank() ? "全行业/远程协作" : indStr);
            job.setTitle(rawTitle);
            job.setCity("远程");
            job.setJobType("FULLTIME");

            int sMin = n.path("salaryMin").asInt(0);
            int sMax = n.path("salaryMax").asInt(0);
            if (sMin > 1000 && sMax >= sMin) {
                // Convert annual USD-ish figure to rough monthly K RMB
                job.setSalaryMin(Math.max(10, Math.min(60, (int) Math.round(sMin * 7.0 / 12000.0))));
                job.setSalaryMax(Math.max(job.getSalaryMin() + 4, Math.min(80, (int) Math.round(sMax * 7.0 / 12000.0))));
            } else {
                job.setSalaryMin(14);
                job.setSalaryMax(26);
            }
            job.setSalaryMonths(12);
            job.setDegreeLevel(2);
            String level = n.path("jobLevel").asText("").toLowerCase(Locale.ROOT);
            job.setExpMinYears(level.contains("senior") || level.contains("director") ? 3 : 0);
            job.setExpMaxYears(level.contains("senior") ? 6 : 3);
            job.setExpLabel(job.getExpMinYears() == 0 ? "经验不限/远程" : "3年以上/远程");

            String desc = stripHtml(n.path("jobDescription").asText(n.path("jobExcerpt").asText("")));
            if (desc.length() > 1600) desc = desc.substring(0, 1600) + "...";
            job.setDescription("【Jobicy 公开全行业招聘源 · " + nvl(n.path("jobGeo").asText("Anywhere")) + "】\n" + desc);
            job.setRequirements("【行业方向】" + indStr + "\n【职级要求】" + nvl(n.path("jobLevel").asText("Any"))
                    + "\n【来源原文】" + job.getSourceUrl());
            job.setWelfareTags(List.of("Jobicy实时同步", "国际远程", "弹性办公"));
            out.add(job);
        }
        return out;
    }

    private record UpsertOutcome(String action, Job job) {}

    private UpsertOutcome upsertExternalJob(RawExternalJob raw, String fallbackGroup, boolean mockFailure) {
        Job existing = jobMapper.selectOne(new LambdaQueryWrapper<Job>()
                .eq(Job::getSourcePlatform, raw.getSourcePlatform())
                .eq(Job::getExternalId, raw.getExternalId())
                .last("LIMIT 1"));

        String[] resolvedCat = jobCategoryService.resolveCategoryPairWithTitle(
                fallbackGroup,
                raw.getCategoryHint(),
                raw.getTitle(),
                String.join(" ", raw.getRawSkills()) + " " + raw.getDescription());

        // Add concise Chinese category tag to English titles so students & bge-m3 match clearly
        String displayTitle = raw.getTitle();
        if (!containsChinese(displayTitle)) {
            displayTitle = displayTitle + "（" + resolvedCat[1] + "）";
        }
        if (displayTitle.length() > 118) {
            displayTitle = displayTitle.substring(0, 118);
        }

        String contentHash = JsonUtil.sha256(displayTitle + "|" + raw.getDescription() + "|" + raw.getRequirements());
        if (existing != null
                && Objects.equals(existing.getTitle(), displayTitle)
                && Objects.equals(existing.getDescription(), raw.getDescription())
                && Objects.equals(existing.getRequirements(), raw.getRequirements())) {
            existing.setSyncedAt(LocalDateTime.now());
            jobMapper.updateById(existing);
            return new UpsertOutcome("SKIPPED", existing);
        }

        Long companyId = findOrCreateCompany(raw.getCompanyName(), raw.getCompanyIndustry(), raw.getCity());

        Job job = existing != null ? existing : new Job();
        job.setCompanyId(companyId);
        job.setHrUserId(1L); // System admin owner for synced public jobs
        job.setTitle(displayTitle);
        job.setJobType(raw.getJobType());
        job.setCategoryGroup(resolvedCat[0]);
        job.setCategory(resolvedCat[1]);
        job.setCity(raw.getCity());
        job.setDistrict("");
        job.setAddress("远程".equals(raw.getCity()) ? "支持远程/分布式办公" : raw.getCity());
        job.setSalaryMin(raw.getSalaryMin());
        job.setSalaryMax(Math.max(raw.getSalaryMin(), raw.getSalaryMax()));
        job.setSalaryMonths(raw.getSalaryMonths());
        job.setDegreeLevel(raw.getDegreeLevel());
        job.setDegreeName(JobService.degreeLevelToName(raw.getDegreeLevel()));
        job.setExpMinYears(raw.getExpMinYears());
        job.setExpMaxYears(raw.getExpMaxYears());
        job.setExpLabel(raw.getExpLabel());
        job.setWelfareTagsJson(JsonUtil.toJson(raw.getWelfareTags()));
        job.setDescription(raw.getDescription());
        job.setRequirements(raw.getRequirements());
        job.setStatus("PUBLISHED");
        job.setSourcePlatform(raw.getSourcePlatform());
        job.setExternalId(raw.getExternalId());
        job.setSourceUrl(raw.getSourceUrl());
        job.setSyncedAt(LocalDateTime.now());
        job.setPublishedAt(LocalDateTime.now());
        if (existing == null) {
            job.setViewCount(0);
            job.setApplyCount(0);
            jobMapper.insert(job);
        } else {
            jobMapper.updateById(job);
            jobSkillMapper.delete(new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, job.getId()));
        }

        // Normalize skills from both explicit tags and full-industry dictionary extraction
        LinkedHashMap<String, SkillNormalizationService.NormalizedSkill> skillMap = new LinkedHashMap<>();
        for (String tag : raw.getRawSkills()) {
            var ns = skillNormalizationService.normalize(tag);
            if (ns.getSkillId() != null) {
                skillMap.putIfAbsent(ns.getNormalizedName(), ns);
            }
        }
        for (var ns : skillNormalizationService.extractFromText(
                displayTitle + "\n" + raw.getDescription() + "\n" + raw.getRequirements())) {
            if (isSkillCompatibleWithGroup(ns.getCategory(), resolvedCat[0], displayTitle)) {
                skillMap.putIfAbsent(ns.getNormalizedName(), ns);
            }
        }

        int idx = 0;
        List<JobSkill> savedSkills = new ArrayList<>();
        for (var ns : skillMap.values()) {
            if (idx >= 8) break;
            JobSkill js = new JobSkill();
            js.setJobId(job.getId());
            js.setSkillId(ns.getSkillId());
            js.setRawName(ns.getRawName());
            js.setNormalizedName(ns.getNormalizedName());
            js.setRequirementType(idx < 5 ? "REQUIRED" : "PREFERRED");
            js.setWeight(ns.getWeight() == null ? BigDecimal.ONE : ns.getWeight());
            jobSkillMapper.insert(js);
            savedSkills.add(js);
            idx++;
        }

        List<String> semTags = new ArrayList<>();
        semTags.add(resolvedCat[0]);
        semTags.add(resolvedCat[1]);
        semTags.add(raw.getSourcePlatform() + "实时");
        savedSkills.stream().map(JobSkill::getNormalizedName).limit(3).forEach(semTags::add);
        job.setSemanticTagsJson(JsonUtil.toJson(semTags));
        jobMapper.updateById(job);

        if (!mockFailure) {
            jobProfileService.ensureJobEmbedding(job, savedSkills);
        } else {
            job.setContentHash(contentHash);
            jobMapper.updateById(job);
        }

        return new UpsertOutcome(existing == null ? "INSERTED" : "UPDATED", job);
    }

    /**
     * Re-cleans existing online synced jobs in MySQL using updated title-weighted category inference
     * and domain-compatible skill extraction, then refreshes embeddings and clears match caches.
     */
    public Map<String, Object> recleanSyncedJobs() {
        skillNormalizationService.reloadCache();
        List<Job> onlineJobs = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .ne(Job::getSourcePlatform, "LOCAL"));
        boolean mockFailure = adminService.isMockAiFailure();
        int cleaned = 0;

        for (Job job : onlineJobs) {
            // Strip any previously appended "（旧分类）" suffix before re-inferring true category
            String baseTitle = job.getTitle() == null ? "" : job.getTitle().replaceAll("（[^（）]{2,16}）$", "").trim();
            String[] resolvedCat = jobCategoryService.resolveCategoryPairWithTitle(
                    "", "", baseTitle, nvl(job.getRequirements()) + " " + nvl(job.getDescription()));

            String displayTitle = baseTitle;
            if (!containsChinese(displayTitle)) {
                displayTitle = displayTitle + "（" + resolvedCat[1] + "）";
            }
            if (displayTitle.length() > 118) displayTitle = displayTitle.substring(0, 118);

            job.setTitle(displayTitle);
            job.setCategoryGroup(resolvedCat[0]);
            job.setCategory(resolvedCat[1]);

            jobSkillMapper.delete(new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, job.getId()));
            LinkedHashMap<String, SkillNormalizationService.NormalizedSkill> skillMap = new LinkedHashMap<>();
            // Prioritize skills explicitly appearing in title first
            for (var ns : skillNormalizationService.extractFromText(displayTitle)) {
                skillMap.putIfAbsent(ns.getNormalizedName(), ns);
            }
            for (var ns : skillNormalizationService.extractFromText(nvl(job.getDescription()) + "\n" + nvl(job.getRequirements()))) {
                if (isSkillCompatibleWithGroup(ns.getCategory(), resolvedCat[0], displayTitle)) {
                    skillMap.putIfAbsent(ns.getNormalizedName(), ns);
                }
            }

            int idx = 0;
            List<JobSkill> savedSkills = new ArrayList<>();
            for (var ns : skillMap.values()) {
                if (idx >= 8) break;
                JobSkill js = new JobSkill();
                js.setJobId(job.getId());
                js.setSkillId(ns.getSkillId());
                js.setRawName(ns.getRawName());
                js.setNormalizedName(ns.getNormalizedName());
                js.setRequirementType(idx < 5 ? "REQUIRED" : "PREFERRED");
                js.setWeight(ns.getWeight() == null ? BigDecimal.ONE : ns.getWeight());
                jobSkillMapper.insert(js);
                savedSkills.add(js);
                idx++;
            }

            List<String> semTags = new ArrayList<>();
            semTags.add(resolvedCat[0]);
            semTags.add(resolvedCat[1]);
            semTags.add(job.getSourcePlatform() + "实时");
            savedSkills.stream().map(JobSkill::getNormalizedName).limit(3).forEach(semTags::add);
            job.setSemanticTagsJson(JsonUtil.toJson(semTags));
            job.setContentHash(""); // Force embedding refresh on modified tags/category
            jobMapper.updateById(job);

            if (!mockFailure) {
                jobProfileService.ensureJobEmbedding(job, savedSkills);
            }
            cleaned++;
        }
        jobProfileService.evictAllMatchCaches();
        return Map.of("cleanedCount", cleaned);
    }

    private boolean isSkillCompatibleWithGroup(String skillCat, String categoryGroup, String title) {
        if (skillCat == null || categoryGroup == null) return true;
        String tLower = title == null ? "" : title.toLowerCase(Locale.ROOT);
        // Domain-specific specialized skill categories shouldn't leak into unrelated job groups via incidental body prose
        return switch (skillCat) {
            case "HR_ADMIN" -> categoryGroup.contains("人力") || categoryGroup.contains("行政") || tLower.contains("hr") || tLower.contains("人力") || tLower.contains("招聘");
            case "HARDWARE" -> categoryGroup.contains("硬件") || categoryGroup.contains("制造") || tLower.contains("嵌入式") || tLower.contains("hardware") || tLower.contains("embedded");
            case "MANUFACTURING" -> categoryGroup.contains("制造") || categoryGroup.contains("硬件") || categoryGroup.contains("供应链");
            case "MEDICAL" -> categoryGroup.contains("医疗") || categoryGroup.contains("医药");
            case "ACCOUNTING" -> categoryGroup.contains("财务") || categoryGroup.contains("金融") || tLower.contains("financial") || tLower.contains("finance") || tLower.contains("account");
            default -> true;
        };
    }

    private Long findOrCreateCompany(String name, String industry, String city) {
        String cleanName = (name == null || name.isBlank()) ? "全球远程开放岗位聚合池（公开源）" : name.trim();
        if (cleanName.length() > 110) cleanName = cleanName.substring(0, 110);
        Company existing = companyMapper.selectOne(new LambdaQueryWrapper<Company>()
                .eq(Company::getName, cleanName)
                .last("LIMIT 1"));
        if (existing != null) return existing.getId();

        Company c = new Company();
        c.setName(cleanName);
        c.setShortName(cleanName.length() > 16 ? cleanName.substring(0, 16) : cleanName);
        c.setIndustry(industry == null || industry.isBlank() ? "全行业/公开招聘源" : (industry.length() > 70 ? industry.substring(0, 70) : industry));
        c.setCompanyType("公开源企业");
        c.setCompanySize("规模详见原文");
        c.setCity(city == null || city.isBlank() ? "远程" : city);
        c.setAddress(c.getCity());
        c.setDescription("通过系统合规公开招聘接口实时同步的招聘企业。");
        companyMapper.insert(c);
        return c.getId();
    }

    private String httpGet(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    private int keywordMatchScore(String text, String[] parts) {
        String lower = text.toLowerCase(Locale.ROOT);
        int score = 0;
        for (String p : parts) {
            if (p.length() >= 2 && lower.contains(p)) score += 2;
        }
        return score;
    }

    private String extractV2exCompany(String title, String content) {
        Matcher m = Pattern.compile("[【\\[]([^【\\]】]{2,20})[】\\]]").matcher(title);
        while (m.find()) {
            String cand = m.group(1).trim();
            if (!cand.matches(".*(招聘|急招|直招|内推|远程|上海|北京|广州|深圳|杭州|成都|武汉|南京).*")) {
                return cand;
            }
        }
        Matcher cm = Pattern.compile("(?:公司名称|关于我们|团队介绍)[：:\\s]+([^\\n\\r。，]{2,24})").matcher(content);
        if (cm.find()) {
            return cm.group(1).trim();
        }
        return "V2EX 酷工作直招企业";
    }

    private String inferChineseCity(String text) {
        for (String c : List.of("广州", "深圳", "北京", "上海", "杭州", "成都", "武汉", "南京", "苏州", "重庆", "西安", "厦门", "远程")) {
            if (text.contains(c)) return c;
        }
        return "远程";
    }

    private int[] parseChineseSalary(String text) {
        Matcher m = Pattern.compile("(\\d{1,2})\\s*[kK千]?\\s*[-~至–—]\\s*(\\d{1,3})\\s*[kK千]").matcher(text);
        if (m.find()) {
            int lo = Integer.parseInt(m.group(1));
            int hi = Integer.parseInt(m.group(2));
            if (lo >= 2 && hi >= lo && hi <= 150) return new int[]{lo, hi};
        }
        return new int[]{15, 28};
    }

    private int[] parseInternationalSalary(String sal) {
        if (sal == null || sal.isBlank()) return new int[]{15, 28};
        String normalized = sal.replace(",", "");
        Matcher m = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*[kK]?\\s*(?:[-~–—]|\\bto\\b)+\\s*\\$?(\\d+(?:\\.\\d+)?)\\s*[kK]?", Pattern.CASE_INSENSITIVE).matcher(normalized);
        if (m.find()) {
            double a = Double.parseDouble(m.group(1));
            double b = Double.parseDouble(m.group(2));
            if (a >= 1000) a /= 1000.0;
            if (b >= 1000) b /= 1000.0;
            boolean isMonthly = normalized.toLowerCase(Locale.ROOT).contains("month");
            if (isMonthly) {
                int lo = Math.max(8, Math.min(60, (int) Math.round(a * 7.0)));
                int hi = Math.max(lo + 4, Math.min(80, (int) Math.round(b * 7.0)));
                return new int[]{lo, hi};
            }
            int lo = Math.max(10, Math.min(60, (int) Math.round(a * 7.0 / 12.0)));
            int hi = Math.max(lo + 4, Math.min(80, (int) Math.round(b * 7.0 / 12.0)));
            return new int[]{lo, hi};
        }
        return new int[]{15, 28};
    }

    private String stripHtml(String html) {
        if (html == null) return "";
        return html.replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|div|li|h[1-6])>", "\n")
                .replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replaceAll("[ \\t\\x0B\\f]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private String cleanSingleLine(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\r\\n]+", " ").replaceAll("\\s{2,}", " ").trim();
    }

    private boolean containsChinese(String s) {
        return s != null && Pattern.compile("[\\u4e00-\\u9fa5]").matcher(s).find();
    }

    private String nvl(String s) {
        return s == null ? "" : s.trim();
    }
}
