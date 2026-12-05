package com.bishe.resume.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
public class MatchItemVO {
    private Long resumeId;
    private Long jobId;
    private JobDetailVO jobDetail;

    private double totalScore;
    private double semanticScore;
    private double skillScore;
    private double experienceScore;
    private double educationScore;
    private double cityScore;
    private double salaryScore;
    private Double rawCosineSimilarity;

    private double constraintPenalty = 1.0;
    private boolean qualified = true;
    private List<String> constraintWarnings = new ArrayList<>();

    private List<String> matchedSkills = new ArrayList<>();
    private List<String> missingSkills = new ArrayList<>();
    private List<String> matchedRequiredSkills = new ArrayList<>();
    private List<String> missingRequiredSkills = new ArrayList<>();
    private List<String> matchedPreferredSkills = new ArrayList<>();
    private List<String> missingPreferredSkills = new ArrayList<>();

    private String ruleSummary;
    private String aiExplanation;
    private String aiModel;
    private boolean degraded;
    private boolean aiExplanationCached;

    private List<Map<String, Object>> dimensions = new ArrayList<>();
}
