package com.bishe.resume.dto;

import com.bishe.resume.entity.Company;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.JobSkill;
import lombok.Data;

import java.util.List;

@Data
public class JobDetailVO {
    private Job job;
    private Company company;
    private String hrName;
    private String hrTitle;
    private List<String> welfareTags;
    private List<String> semanticTags;
    private List<JobSkill> requiredSkills;
    private List<JobSkill> preferredSkills;
    private boolean favorited;
    private boolean applied;
}
