package com.bishe.resume.dto;

import com.bishe.resume.entity.Resume;
import com.bishe.resume.entity.ResumeEducation;
import com.bishe.resume.entity.ResumeExperience;
import com.bishe.resume.entity.ResumeProject;
import com.bishe.resume.entity.ResumeSkill;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class TalentProfileVO {
    private Resume resume;
    private List<String> certificates;
    private List<String> semanticTags;
    private List<ResumeEducation> educations;
    private List<ResumeExperience> experiences;
    private List<ResumeProject> projects;
    private List<ResumeSkill> skills;
    private Map<String, Long> skillCategoryDistribution;
    private List<Map<String, Object>> abilityRadar;
    private boolean hasEmbedding;
    private boolean cacheHit;
}
