package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("resume_advice")
public class ResumeAdvice {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resumeId;
    private Long jobId;
    private String resumeHash;
    private String jobHash;
    private String missingKeywordsJson;
    private String skillGapAnalysis;
    private String starRewritesJson;
    private String overallAdvice;
    private String aiModel;
    private Integer degraded;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
