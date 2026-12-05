package com.bishe.resume.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ResumeAdviceVO {
    private Long id;
    private Long resumeId;
    private Long jobId;
    private String jobTitle;
    private String companyName;
    private String jobCity;
    private String salaryRange;

    private MatchItemVO matchSummary;
    private List<MissingKeywordItem> missingKeywords = new ArrayList<>();
    private String skillGapAnalysis;
    private List<StarRewriteItem> starRewrites = new ArrayList<>();
    private String overallAdvice;

    private String aiModel;
    private boolean degraded;
    private boolean cacheHit;
    private String updatedAt;

    @Data
    public static class MissingKeywordItem {
        private String keyword;
        private String priority; // HIGH / MEDIUM
        private String reason;
        private String suggestedSection;
    }

    @Data
    public static class StarRewriteItem {
        private String projectName;
        private String originalText;
        private String rewrittenText;
        private String situation;
        private String task;
        private String action;
        private String result;
        private List<String> placeholdersToFill = new ArrayList<>();
        private List<String> improvementPoints = new ArrayList<>();
    }
}
