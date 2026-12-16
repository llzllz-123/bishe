package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.JobSkill;
import com.bishe.resume.mapper.JobMapper;
import com.bishe.resume.mapper.JobSkillMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Maintains structured Job Profile: semantic tags, SHA-256 content hash,
 * Ollama bge-m3 dense vector persistence, and vector cosine similarity helpers.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobProfileService {
    public static final String MATCH_REC_CACHE_PREFIX = "match:rec:";
    public static final String MATCH_CATALOG_VER_KEY = "match:catalog:ver";
    public static final String MATCH_RESUME_VER_PREFIX = "match:resume:ver:";

    private final JobMapper jobMapper;
    private final JobSkillMapper jobSkillMapper;
    private final AiGatewayService aiGatewayService;
    private final StringRedisTemplate redisTemplate;

    public String buildJobSemanticText(Job job, List<JobSkill> skills) {
        StringBuilder sb = new StringBuilder();
        sb.append("岗位名称:").append(nullToEmpty(job.getTitle()))
          .append(" 所属行业:").append(nullToEmpty(job.getCategoryGroup()))
          .append(" 职能分类:").append(nullToEmpty(job.getCategory()))
          .append(" 求职类型:").append(nullToEmpty(job.getJobType()))
          .append(" 工作城市:").append(nullToEmpty(job.getCity()))
          .append(" 最低学历:").append(nullToEmpty(job.getDegreeName()))
          .append(" 经验要求:").append(nullToEmpty(job.getExpLabel())).append("\n");

        List<String> reqSkills = skills == null ? List.of() : skills.stream()
                .filter(s -> "REQUIRED".equalsIgnoreCase(s.getRequirementType()))
                .map(JobSkill::getNormalizedName)
                .toList();
        List<String> prefSkills = skills == null ? List.of() : skills.stream()
                .filter(s -> !"REQUIRED".equalsIgnoreCase(s.getRequirementType()))
                .map(JobSkill::getNormalizedName)
                .toList();

        if (!reqSkills.isEmpty()) {
            sb.append("必需技能:").append(String.join(",", reqSkills)).append("\n");
        }
        if (!prefSkills.isEmpty()) {
            sb.append("加分技能:").append(String.join(",", prefSkills)).append("\n");
        }
        sb.append("岗位职责:").append(nullToEmpty(job.getDescription())).append("\n");
        sb.append("任职要求:").append(nullToEmpty(job.getRequirements()));
        return sb.toString();
    }

    /**
     * Ensures a single job has up-to-date contentHash, semanticTags, and bge-m3 embedding.
     * Returns true if embedding is available after ensure.
     */
    public boolean ensureJobEmbedding(Job job, List<JobSkill> skills) {
        if (job == null) return false;
        String doc = buildJobSemanticText(job, skills);
        String newHash = JsonUtil.sha256(doc);
        boolean dirty = false;

        if (job.getSemanticTagsJson() == null || job.getSemanticTagsJson().isBlank() || "[]".equals(job.getSemanticTagsJson())) {
            List<String> tags = new ArrayList<>();
            if (job.getCategory() != null && !job.getCategory().isBlank()) tags.add(job.getCategory());
            if (skills != null) {
                skills.stream().map(JobSkill::getNormalizedName).distinct().limit(4).forEach(tags::add);
            }
            job.setSemanticTagsJson(JsonUtil.toJson(tags));
            dirty = true;
        }

        boolean hashChanged = !newHash.equals(job.getContentHash());
        boolean missingVec = job.getEmbeddingJson() == null || job.getEmbeddingJson().length() < 20;

        if (hashChanged || missingVec) {
            job.setContentHash(newHash);
            dirty = true;
            float[] vec = aiGatewayService.embedText(doc);
            if (vec != null && vec.length > 0) {
                job.setEmbeddingJson(JsonUtil.toJson(vec));
                job.setEmbeddingModel("bge-m3:latest");
            } else if (hashChanged) {
                // Content changed while embedding unavailable -> clear stale vector
                job.setEmbeddingJson(null);
                job.setEmbeddingModel("");
            }
        }

        if (dirty) {
            jobMapper.updateById(job);
        }
        return job.getEmbeddingJson() != null && job.getEmbeddingJson().length() >= 20;
    }

    public void rebuildJobEmbedding(Long jobId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) return;
        List<JobSkill> skills = jobSkillMapper.selectList(
                new LambdaQueryWrapper<JobSkill>().eq(JobSkill::getJobId, jobId));
        ensureJobEmbedding(job, skills);
        evictAllMatchCaches();
    }

    public int ensurePublishedJobEmbeddings(List<Job> jobs, Map<Long, List<JobSkill>> skillMap) {
        int embeddedCount = 0;
        for (Job job : jobs) {
            List<JobSkill> skills = skillMap.getOrDefault(job.getId(), Collections.emptyList());
            if (ensureJobEmbedding(job, skills)) {
                embeddedCount++;
            }
        }
        return embeddedCount;
    }

    public String getCatalogVersion() {
        try {
            String v = redisTemplate.opsForValue().get(MATCH_CATALOG_VER_KEY);
            return (v == null || v.isBlank()) ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    public String getResumeCacheVersion(Long resumeId) {
        if (resumeId == null) return "0";
        try {
            String v = redisTemplate.opsForValue().get(MATCH_RESUME_VER_PREFIX + resumeId);
            return (v == null || v.isBlank()) ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    /**
     * O(1) non-blocking global recommendation cache invalidation via version key bump (avoids Redis KEYS *).
     */
    public void evictAllMatchCaches() {
        try {
            redisTemplate.opsForValue().increment(MATCH_CATALOG_VER_KEY);
        } catch (Exception e) {
            log.warn("Failed to bump global match cache version: {}", e.getMessage());
        }
    }

    /**
     * O(1) per-resume recommendation cache invalidation via version key bump (avoids Redis KEYS *).
     */
    public void evictResumeMatchCaches(Long resumeId) {
        if (resumeId == null) return;
        try {
            redisTemplate.opsForValue().increment(MATCH_RESUME_VER_PREFIX + resumeId);
        } catch (Exception e) {
            log.warn("Failed to bump match cache version for resume {}: {}", resumeId, e.getMessage());
        }
    }

    public static float[] parseVector(String embeddingJson) {
        if (embeddingJson == null || embeddingJson.length() < 20) return null;
        return JsonUtil.fromJson(embeddingJson, float[].class);
    }

    public static Double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) return null;
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA <= 1e-12 || normB <= 1e-12) return null;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
