package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("resume")
public class Resume {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String title;
    private Integer isDefault;
    private Integer isPublic;
    private Long parseTaskId;
    @JsonIgnore
    private String sourceFilePath;
    private String sourceFileName;
    private String sourceFileType;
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
    private String jobType;
    private String selfSummary;
    private String certificatesJson;
    private String semanticTagsJson;
    private String profileSummary;
    private Integer completenessScore;
    private String contentHash;
    @JsonIgnore
    private String embeddingJson;
    private String embeddingModel;
    private String aiModel;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
