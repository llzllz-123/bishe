package com.bishe.resume.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class HrCandidateItemVO {
    private Long resumeId;
    private Long userId;
    private String title;
    private String candidateName;
    private String gender;
    private Integer age;
    private String currentCity;
    private String expectedCity;
    private String expectedPosition;
    private Integer expectedSalaryMin;
    private Integer expectedSalaryMax;
    private String jobType;
    private Integer highestDegreeLevel;
    private String highestDegreeName;
    private Integer graduationYear;
    private BigDecimal totalExpYears;
    private Integer completenessScore;
    private String profileSummary;
    private String schoolName;
    private String major;
    private boolean hasEmbedding;
    private List<String> semanticTags = new ArrayList<>();
    private List<String> skills = new ArrayList<>();
    private MatchItemVO match;
}
