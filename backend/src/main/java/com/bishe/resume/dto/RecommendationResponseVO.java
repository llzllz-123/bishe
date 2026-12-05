package com.bishe.resume.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class RecommendationResponseVO {
    private Long resumeId;
    private String resumeTitle;
    private String candidateName;
    private int totalJobsEvaluated;
    private int filteredOutCount;
    private int returnedCount;
    private boolean degraded;
    private String degradedReason;
    private boolean cacheHit;
    private long elapsedMs;
    private Map<String, Double> weights = new LinkedHashMap<>();
    private List<MatchItemVO> items = new ArrayList<>();
}
