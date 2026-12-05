package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("match_result")
public class MatchResult {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resumeId;
    private Long jobId;
    private String resumeHash;
    private String jobHash;
    private BigDecimal totalScore;
    private BigDecimal semanticScore;
    private BigDecimal skillScore;
    private BigDecimal experienceScore;
    private BigDecimal educationScore;
    private BigDecimal cityScore;
    private BigDecimal salaryScore;
    private BigDecimal constraintPenalty;
    private String constraintWarningsJson;
    private String matchedSkillsJson;
    private String missingSkillsJson;
    private String ruleSummary;
    private String aiExplanation;
    private String aiModel;
    private Integer degraded;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
