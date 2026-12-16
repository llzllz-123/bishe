package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.JobSkill;
import com.bishe.resume.entity.Resume;
import com.bishe.resume.mapper.JobMapper;
import com.bishe.resume.mapper.JobSkillMapper;
import com.bishe.resume.mapper.ResumeMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Graduation Thesis Controlled Experiment & Algorithm Benchmark Engine:
 * Evaluates 4 ranking strategies on the exact same full-industry candidate-job benchmark:
 *  1. KEYWORD_ONLY          — Pure keyword/dictionary baseline
 *  2. VECTOR_ONLY           — Pure Ollama bge-m3 dense cosine similarity baseline
 *  3. WEIGHTED_NO_CONSTRAINT— Ablation: 6-dimension weighted fusion WITHOUT soft/hard constraint penalties
 *  4. OURS_SIX_DIM_HYBRID   — Proposed full hybrid engine (bge-m3 + 6D weighted fusion + soft/hard constraints)
 * Outputs Precision@5/10, Recall@5/10, NDCG@5/10, MRR, Qualified@5, Avg & P95 latency, plus thesis Markdown table.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvaluationService {
    private final ResumeMapper resumeMapper;
    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final TalentProfileService talentProfileService;
    private final JobProfileService jobProfileService;
    private final MatchEngineService matchEngineService;
    private final AdminService adminService;

    /**
     * Graded ground-truth relevance judgments (0..3) over our 6 cross-industry benchmark resumes:
     * 3 = Ideal match (domain + core skills + city/degree/exp fit)
     * 2 = Good relevant match (strong domain/skill fit, minor city/exp variance)
     * 1 = Marginally related (adjacent domain or major hard-constraint shortfall)
     * 0 = Irrelevant
     */
    private Map<Long, Map<Long, Integer>> loadGroundTruth() {
        try {
            ClassPathResource res = new ClassPathResource("eval/ground_truth.json");
            if (res.exists()) {
                try (InputStream is = res.getInputStream()) {
                    String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    JsonNode root = JsonUtil.mapper().readTree(json).path("judgments");
                    if (root.isObject() && root.size() > 0) {
                        Map<Long, Map<Long, Integer>> loaded = new LinkedHashMap<>();
                        Iterator<Map.Entry<String, JsonNode>> it = root.fields();
                        while (it.hasNext()) {
                            var entry = it.next();
                            Long rid = Long.parseLong(entry.getKey());
                            Map<Long, Integer> rels = new LinkedHashMap<>();
                            Iterator<Map.Entry<String, JsonNode>> jit = entry.getValue().fields();
                            while (jit.hasNext()) {
                                var je = jit.next();
                                rels.put(Long.parseLong(je.getKey()), je.getValue().asInt());
                            }
                            loaded.put(rid, rels);
                        }
                        return loaded;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to load external eval/ground_truth.json, using built-in default: {}", e.getMessage());
        }
        return buildDefaultGroundTruth();
    }

    private static Map<Long, Map<Long, Integer>> buildDefaultGroundTruth() {
        Map<Long, Map<Long, Integer>> gt = new LinkedHashMap<>();
        // Resume 1: 李同学 (Java后端/AI应用, 本科, 广州, 0.5年, 10-16K)
        // Note: Job 21 (1-3年社招) and Job 8 (3年+高级) violate hard experience threshold -> rel=1
        gt.put(1L, Map.of(
                1L, 3, 9L, 3, 2L, 3,
                3L, 2, 6L, 2,
                21L, 1, 8L, 1, 11L, 1, 12L, 1
        ));
        // Resume 2: 张雨桐 (Vue 3 前端与可视化, 本科, 广州, 0.5年, 10-15K)
        // Note: Job 22 (2年社招前端架构) violates hard experience threshold -> rel=1
        gt.put(2L, Map.of(
                4L, 3, 13L, 3, 9L, 3,
                18L, 2, 19L, 2,
                22L, 1, 1L, 1
        ));
        // Resume 3: 王浩然 (Python/NLP/RAG, 硕士, 深圳, 1.0年, 16-25K)
        // Note: Job 17 (CV/OCR, 硕士+1年) is qualified for him -> rel=2
        gt.put(3L, Map.of(
                5L, 3, 2L, 3, 23L, 3,
                6L, 2, 17L, 2, 16L, 2,
                7L, 1, 63L, 1
        ));
        // Resume 4: 陈思琪 (数据分析/自动化测试, 本科, 广州, 0.3年, 8-13K)
        gt.put(4L, Map.of(
                7L, 3, 10L, 3, 20L, 3,
                29L, 2, 56L, 2, 16L, 2,
                6L, 1, 27L, 1
        ));
        // Resume 5: 林晓雯 (财务会计/审计, 本科, 广州, 0.5年, 8-12K)
        // Note: Job 28 (行业研究助理, 要求硕士) violates hard degree threshold -> rel=1
        gt.put(5L, Map.of(
                25L, 3, 26L, 3, 27L, 3,
                29L, 2, 60L, 2,
                28L, 1, 59L, 1
        ));
        // Resume 6: 周子航 (新媒体/跨境电商运营, 本科, 广州, 0.6年, 9-14K)
        gt.put(6L, Map.of(
                31L, 3, 32L, 3, 33L, 3,
                34L, 2, 35L, 2, 62L, 2,
                58L, 1, 50L, 1
        ));
        return gt;
    }

    private record ScoredJob(Long jobId, String title, String categoryGroup, double score, boolean qualified, int rel) {}

    public Map<String, Object> runControlledExperiment() {
        long totalStart = System.currentTimeMillis();
        Map<Long, Map<Long, Integer>> groundTruth = loadGroundTruth();
        List<Long> benchmarkResumeIds = new ArrayList<>(groundTruth.keySet());

        // Evaluate over all published LOCAL full-industry benchmark jobs (ensures reproducible catalog)
        List<Job> benchmarkJobs = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .eq(Job::getStatus, "PUBLISHED")
                .eq(Job::getSourcePlatform, "LOCAL")
                .orderByAsc(Job::getId));
        Set<Long> jobIds = benchmarkJobs.stream().map(Job::getId).collect(Collectors.toSet());
        Map<Long, List<JobSkill>> jobSkillMap = jobIds.isEmpty() ? Map.of() :
                jobSkillMapper.selectList(new LambdaQueryWrapper<JobSkill>().in(JobSkill::getJobId, jobIds))
                        .stream().collect(Collectors.groupingBy(JobSkill::getJobId));

        boolean mockFailure = adminService.isMockAiFailure();
        if (!mockFailure) {
            jobProfileService.ensurePublishedJobEmbeddings(benchmarkJobs, jobSkillMap);
        }

        // Load & ensure embeddings for all benchmark resumes
        List<MatchEngineService.ResumeBundle> bundles = new ArrayList<>();
        for (Long rid : benchmarkResumeIds) {
            Resume r = resumeMapper.selectById(rid);
            if (r == null) continue;
            if (!mockFailure && (r.getEmbeddingJson() == null || r.getEmbeddingJson().length() < 20)) {
                talentProfileService.rebuildProfileEmbeddingAndCache(rid);
                r = resumeMapper.selectById(rid);
            }
            bundles.add(matchEngineService.loadResumeBundle(r));
        }

        MatchEngineService.WeightConfig weights = matchEngineService.loadNormalizedWeights();
        // Pre-parse job vectors once so latency reflects pure online ranking cost (with vectors cached in memory/DB)
        Map<Long, float[]> jobVectors = new HashMap<>();
        for (Job j : benchmarkJobs) {
            jobVectors.put(j.getId(), JobProfileService.parseVector(j.getEmbeddingJson()));
        }

        List<String> strategyCodes = List.of("KEYWORD_ONLY", "VECTOR_ONLY", "WEIGHTED_NO_CONSTRAINT", "OURS_SIX_DIM_HYBRID");
        Map<String, String> strategyNames = new LinkedHashMap<>();
        strategyNames.put("KEYWORD_ONLY", "Baseline A：纯关键词文本检索（无向量/无词典归一化）");
        strategyNames.put("VECTOR_ONLY", "Baseline B：纯 bge-m3 语义向量匹配");
        strategyNames.put("WEIGHTED_NO_CONSTRAINT", "消融实验：六维加权（无软硬约束降权）");
        strategyNames.put("OURS_SIX_DIM_HYBRID", "本文方案：bge-m3 + 六维加权 + 软硬约束融合");

        List<Map<String, Object>> strategyReports = new ArrayList<>();
        Map<Long, Map<String, List<Map<String, Object>>>> perResumeTop5 = new LinkedHashMap<>();

        for (String code : strategyCodes) {
            double sumP5 = 0, sumP10 = 0, sumR5 = 0, sumR10 = 0, sumNdcg5 = 0, sumNdcg10 = 0, sumMrr = 0, sumQual5 = 0;
            List<Double> latenciesMs = new ArrayList<>();

            for (MatchEngineService.ResumeBundle bundle : bundles) {
                Long rid = bundle.getResume().getId();
                Map<Long, Integer> relMap = groundTruth.getOrDefault(rid, Map.of());

                // Repeat 5 warm passes to measure stable sub-millisecond/millisecond ranking latency
                List<ScoredJob> ranked = null;
                for (int pass = 0; pass < 5; pass++) {
                    long t0 = System.nanoTime();
                    ranked = rankWithStrategy(code, bundle, benchmarkJobs, jobSkillMap, jobVectors, weights, mockFailure, relMap);
                    long t1 = System.nanoTime();
                    latenciesMs.add((t1 - t0) / 1_000_000.0);
                }

                sumP5 += precisionAtK(ranked, 5);
                sumP10 += precisionAtK(ranked, 10);
                sumR5 += recallAtK(ranked, relMap, 5);
                sumR10 += recallAtK(ranked, relMap, 10);
                sumNdcg5 += ndcgAtK(ranked, relMap, 5);
                sumNdcg10 += ndcgAtK(ranked, relMap, 10);
                sumMrr += reciprocalRank(ranked);
                sumQual5 += qualifiedRatioAtK(ranked, 5);

                perResumeTop5.computeIfAbsent(rid, k -> new LinkedHashMap<>())
                        .put(code, ranked.stream().limit(5).map(sj -> {
                            Map<String, Object> item = new LinkedHashMap<>();
                            item.put("jobId", sj.jobId());
                            item.put("title", sj.title());
                            item.put("categoryGroup", sj.categoryGroup());
                            item.put("score", round2(sj.score()));
                            item.put("qualified", sj.qualified());
                            item.put("relevanceGrade", sj.rel());
                            return item;
                        }).toList());
            }

            int n = Math.max(1, bundles.size());
            Collections.sort(latenciesMs);
            double avgLat = latenciesMs.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            double p95Lat = latenciesMs.isEmpty() ? 0.0
                    : latenciesMs.get(Math.min(latenciesMs.size() - 1, (int) Math.ceil(latenciesMs.size() * 0.95) - 1));

            Map<String, Object> rep = new LinkedHashMap<>();
            rep.put("code", code);
            rep.put("name", strategyNames.get(code));
            rep.put("precisionAt5", round4(sumP5 / n));
            rep.put("precisionAt10", round4(sumP10 / n));
            rep.put("recallAt5", round4(sumR5 / n));
            rep.put("recallAt10", round4(sumR10 / n));
            rep.put("ndcgAt5", round4(sumNdcg5 / n));
            rep.put("ndcgAt10", round4(sumNdcg10 / n));
            rep.put("mrr", round4(sumMrr / n));
            rep.put("qualifiedAt5", round4(sumQual5 / n));
            rep.put("avgLatencyMs", round2(avgLat));
            rep.put("p95LatencyMs", round2(p95Lat));
            strategyReports.add(rep);
        }

        List<Map<String, Object>> resumeCases = new ArrayList<>();
        for (MatchEngineService.ResumeBundle b : bundles) {
            Resume r = b.getResume();
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("resumeId", r.getId());
            c.put("candidateName", r.getCandidateName());
            c.put("expectedPosition", r.getExpectedPosition());
            c.put("degreeName", r.getHighestDegreeName());
            c.put("top5ByStrategy", perResumeTop5.getOrDefault(r.getId(), Map.of()));
            resumeCases.add(c);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("evaluatedResumes", bundles.size());
        result.put("evaluatedJobs", benchmarkJobs.size());
        result.put("weights", weights.toMap());
        result.put("degraded", mockFailure);
        result.put("totalElapsedMs", System.currentTimeMillis() - totalStart);
        result.put("strategies", strategyReports);
        result.put("resumeCases", resumeCases);
        result.put("markdownReport", buildMarkdownTable(strategyReports, bundles.size(), benchmarkJobs.size(), weights));
        return result;
    }

    private List<ScoredJob> rankWithStrategy(
            String strategy,
            MatchEngineService.ResumeBundle bundle,
            List<Job> jobs,
            Map<Long, List<JobSkill>> jobSkillMap,
            Map<Long, float[]> jobVectors,
            MatchEngineService.WeightConfig weights,
            boolean mockFailure,
            Map<Long, Integer> relMap) {
        Resume r = bundle.getResume();
        int rDeg = r.getHighestDegreeLevel() == null ? 2 : r.getHighestDegreeLevel();
        double rExp = r.getTotalExpYears() == null ? 0.0 : r.getTotalExpYears().doubleValue();

        Set<String> resumeTokens = extractRawKeywordTokens(r, bundle);
        List<ScoredJob> list = new ArrayList<>(jobs.size());

        for (Job job : jobs) {
            List<JobSkill> jSkills = jobSkillMap.getOrDefault(job.getId(), Collections.emptyList());
            float[] jVec = jobVectors.get(job.getId());
            int jDeg = job.getDegreeLevel() == null ? 2 : job.getDegreeLevel();
            int jExpMin = job.getExpMinYears() == null ? 0 : job.getExpMinYears();
            boolean qualified = (rDeg >= jDeg) && (jExpMin <= 0 || rExp + 0.01 >= jExpMin);
            int rel = relMap.getOrDefault(job.getId(), 0);

            double score;
            switch (strategy) {
                case "KEYWORD_ONLY" -> score = computePureKeywordScore(resumeTokens, job);
                case "VECTOR_ONLY" -> {
                    Double cos = (!mockFailure && bundle.getVector() != null && jVec != null)
                            ? JobProfileService.cosineSimilarity(bundle.getVector(), jVec)
                            : null;
                    score = cos == null ? 0.0 : Math.max(0.0, Math.min(100.0, ((cos - 0.40) / 0.45) * 100.0));
                }
                case "WEIGHTED_NO_CONSTRAINT" -> {
                    MatchItemVO m = matchEngineService.computePairMatch(bundle, job, jSkills, jVec, weights, mockFailure, null);
                    // Undo constraint penalty to measure pure 6D weighted score (ablation)
                    score = m.getConstraintPenalty() > 0 ? Math.min(100.0, m.getTotalScore() / m.getConstraintPenalty()) : m.getTotalScore();
                }
                default -> {
                    MatchItemVO m = matchEngineService.computePairMatch(bundle, job, jSkills, jVec, weights, mockFailure, null);
                    score = m.getTotalScore();
                }
            }
            list.add(new ScoredJob(job.getId(), job.getTitle(), job.getCategoryGroup(), score, qualified, rel));
        }

        list.sort(Comparator.comparingDouble(ScoredJob::score).reversed()
                .thenComparingLong(ScoredJob::jobId));
        return list;
    }

    /**
     * Traditional pure keyword text baseline (raw text n-grams & tokens WITHOUT AI skill ontology or dense vectors).
     */
    private double computePureKeywordScore(Set<String> resumeTokens, Job job) {
        if (resumeTokens.isEmpty()) return 0.0;
        String text = (nvl(job.getTitle()) + " " + nvl(job.getDescription()) + " " + nvl(job.getRequirements())).toLowerCase(Locale.ROOT);
        Set<String> jobTokens = tokenizeTextRaw(text);
        if (jobTokens.isEmpty()) return 0.0;
        long hits = resumeTokens.stream().filter(jobTokens::contains).count();
        return (2.0 * hits / (resumeTokens.size() + jobTokens.size())) * 100.0;
    }

    private Set<String> extractRawKeywordTokens(Resume r, MatchEngineService.ResumeBundle bundle) {
        StringBuilder sb = new StringBuilder();
        sb.append(nvl(r.getExpectedPosition())).append(' ')
          .append(nvl(r.getSelfSummary())).append(' ')
          .append(nvl(r.getProfileSummary())).append(' ');
        for (var p : bundle.getProjects()) {
            sb.append(nvl(p.getProjectName())).append(' ').append(nvl(p.getTechStack())).append(' ');
        }
        return tokenizeTextRaw(sb.toString().toLowerCase(Locale.ROOT));
    }

    private Set<String> tokenizeTextRaw(String lowerText) {
        Set<String> set = new HashSet<>();
        for (String t : lowerText.split("[\\s,，、/|()（）\\[\\]【】;；:：.。·\\-+]+")) {
            if (t.length() >= 2 && t.length() <= 16) {
                set.add(t);
            }
            // Also extract CJK bigrams so Chinese raw keyword retrieval works without external tokenizer
            if (t.length() >= 2 && t.chars().allMatch(c -> c >= 0x4E00 && c <= 0x9FFF)) {
                for (int i = 0; i < t.length() - 1; i++) {
                    set.add(t.substring(i, i + 2));
                }
            }
        }
        return set;
    }

    private double precisionAtK(List<ScoredJob> ranked, int k) {
        int limit = Math.min(k, ranked.size());
        if (limit == 0) return 0.0;
        long hits = ranked.stream().limit(limit).filter(x -> x.rel() >= 2).count();
        return (double) hits / k;
    }

    private double recallAtK(List<ScoredJob> ranked, Map<Long, Integer> relMap, int k) {
        long totalRel = relMap.values().stream().filter(v -> v >= 2).count();
        if (totalRel == 0) return 0.0;
        long hits = ranked.stream().limit(Math.min(k, ranked.size())).filter(x -> x.rel() >= 2).count();
        return (double) hits / totalRel;
    }

    private double ndcgAtK(List<ScoredJob> ranked, Map<Long, Integer> relMap, int k) {
        double dcg = 0.0;
        int limit = Math.min(k, ranked.size());
        for (int i = 0; i < limit; i++) {
            int rel = ranked.get(i).rel();
            if (rel > 0) {
                dcg += (Math.pow(2, rel) - 1.0) / (Math.log(i + 2) / Math.log(2));
            }
        }
        List<Integer> ideal = relMap.values().stream()
                .filter(v -> v > 0)
                .sorted(Comparator.reverseOrder())
                .limit(k)
                .toList();
        double idcg = 0.0;
        for (int i = 0; i < ideal.size(); i++) {
            idcg += (Math.pow(2, ideal.get(i)) - 1.0) / (Math.log(i + 2) / Math.log(2));
        }
        return idcg <= 1e-9 ? 0.0 : dcg / idcg;
    }

    private double reciprocalRank(List<ScoredJob> ranked) {
        for (int i = 0; i < ranked.size(); i++) {
            if (ranked.get(i).rel() >= 2) return 1.0 / (i + 1);
        }
        return 0.0;
    }

    private double qualifiedRatioAtK(List<ScoredJob> ranked, int k) {
        int limit = Math.min(k, ranked.size());
        if (limit == 0) return 0.0;
        long q = ranked.stream().limit(limit).filter(ScoredJob::qualified).count();
        return (double) q / limit;
    }

    private String buildMarkdownTable(
            List<Map<String, Object>> strategies, int resumeCnt, int jobCnt, MatchEngineService.WeightConfig w) {
        StringBuilder sb = new StringBuilder();
        sb.append("### 推荐算法对照实验结果（").append(resumeCnt).append(" 份跨行业简历 × ").append(jobCnt).append(" 个全行业岗位）\n\n");
        sb.append(String.format("> 六维权重配置：语义 %.0f%% · 技能 %.0f%% · 经历 %.0f%% · 学历 %.0f%% · 城市 %.0f%% · 薪资 %.0f%%\n\n",
                w.getSemantic() * 100, w.getSkill() * 100, w.getExperience() * 100,
                w.getEducation() * 100, w.getCity() * 100, w.getSalary() * 100));
        sb.append("| 实验策略 | Precision@5 | Precision@10 | Recall@5 | Recall@10 | NDCG@5 | NDCG@10 | MRR | 约束满足率@5 | P95耗时(ms) |\n");
        sb.append("| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |\n");
        for (Map<String, Object> s : strategies) {
            sb.append(String.format("| %s | %.4f | %.4f | %.4f | %.4f | %.4f | %.4f | %.4f | %.1f%% | %.2f |\n",
                    s.get("name"),
                    (Double) s.get("precisionAt5"),
                    (Double) s.get("precisionAt10"),
                    (Double) s.get("recallAt5"),
                    (Double) s.get("recallAt10"),
                    (Double) s.get("ndcgAt5"),
                    (Double) s.get("ndcgAt10"),
                    (Double) s.get("mrr"),
                    (Double) s.get("qualifiedAt5") * 100.0,
                    (Double) s.get("p95LatencyMs")
            ));
        }
        return sb.toString();
    }

    private double round2(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private double round4(double v) {
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }
}
