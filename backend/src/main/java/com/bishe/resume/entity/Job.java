package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("job")
public class Job {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long companyId;
    private Long hrUserId;
    private String title;
    private String jobType;
    private String categoryGroup;
    private String category;
    private String city;
    private String district;
    private String address;
    private Integer salaryMin;
    private Integer salaryMax;
    private Integer salaryMonths;
    private Integer degreeLevel;
    private String degreeName;
    private Integer expMinYears;
    private Integer expMaxYears;
    private String expLabel;
    private String welfareTagsJson;
    private String description;
    private String requirements;
    private String semanticTagsJson;
    private String status;
    private String sourcePlatform;
    private String externalId;
    private String sourceUrl;
    private LocalDateTime syncedAt;
    private String rejectReason;
    private String contentHash;
    @JsonIgnore
    private String embeddingJson;
    private String embeddingModel;
    private Integer viewCount;
    private Integer applyCount;
    private LocalDateTime publishedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
