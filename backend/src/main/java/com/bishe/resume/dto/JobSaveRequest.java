package com.bishe.resume.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class JobSaveRequest {
    @NotBlank(message = "岗位名称不能为空")
    private String title;
    private String jobType = "CAMPUS";
    private String categoryGroup = "互联网与IT技术";
    private String category = "后端开发";
    @NotBlank(message = "工作城市不能为空")
    private String city;
    private String district;
    private String address;
    private Integer salaryMin = 10;
    private Integer salaryMax = 16;
    private Integer salaryMonths = 14;
    private Integer degreeLevel = 2;
    private String degreeName = "本科";
    private Integer expMinYears = 0;
    private Integer expMaxYears = 2;
    private String expLabel = "应届生/校招";
    private List<String> welfareTags = new ArrayList<>();
    @NotBlank(message = "岗位职责不能为空")
    private String description;
    @NotBlank(message = "任职要求不能为空")
    private String requirements;
    private List<String> requiredSkills = new ArrayList<>();
    private List<String> preferredSkills = new ArrayList<>();
    private List<String> semanticTags = new ArrayList<>();
}
