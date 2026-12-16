package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("resume_parse_task")
public class ResumeParseTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long resumeId;
    private String originalFilename;
    @JsonIgnore
    private String storedPath;
    private String fileType;
    private Long fileSize;
    private String status;
    private Integer progress;
    private Integer usedOcr;
    private BigDecimal ocrConfidence;
    @JsonIgnore
    private String rawText;
    private String desensitizedText;
    @JsonIgnore
    private String desensitizeMapJson;
    private String extractedJson;
    private String warningsJson;
    private String errorMessage;
    private String modelUsed;
    private Long durationMs;
    private Integer retryCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
