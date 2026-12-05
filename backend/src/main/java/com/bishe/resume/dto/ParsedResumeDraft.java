package com.bishe.resume.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class ParsedResumeDraft {
    private String title;
    private String candidateName;
    private String gender;
    private Integer age;
    private String phone;
    private String email;
    private String currentCity;
    private Integer highestDegreeLevel;
    private String highestDegreeName;
    private Integer graduationYear;
    private BigDecimal totalExpYears;
    private String expectedPosition;
    private String expectedCity;
    private Integer expectedSalaryMin;
    private Integer expectedSalaryMax;
    private String jobType; // CAMPUS / INTERN / FULLTIME
    private String selfSummary;
    private List<String> certificates = new ArrayList<>();
    private List<String> semanticTags = new ArrayList<>();
    private String profileSummary;
    private List<EducationItem> educations = new ArrayList<>();
    private List<ExperienceItem> experiences = new ArrayList<>();
    private List<ProjectItem> projects = new ArrayList<>();
    private List<SkillItem> skills = new ArrayList<>();

    @Data
    public static class EducationItem {
        private String schoolName;
        private String major;
        private Integer degreeLevel;
        private String degreeName;
        private String startDate;
        private String endDate;
        private String gpaOrRank;
        private String description;
    }

    @Data
    public static class ExperienceItem {
        private String companyName;
        private String jobTitle;
        private String industry;
        private String startDate;
        private String endDate;
        private Integer isInternship;
        private String description;
    }

    @Data
    public static class ProjectItem {
        private String projectName;
        private String roleName;
        private String techStack;
        private String startDate;
        private String endDate;
        private String description;
        private String achievements;
    }

    @Data
    public static class SkillItem {
        private String rawName;
        private String normalizedName;
        private Long skillId;
        private String category;
        private String proficiency;
    }
}
