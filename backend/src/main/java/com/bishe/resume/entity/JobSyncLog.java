package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("job_sync_log")
public class JobSyncLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String triggerType;
    private String sourcePlatform;
    private String queryKeyword;
    private String categoryGroup;
    private Integer fetchedCount;
    private Integer insertedCount;
    private Integer updatedCount;
    private Integer skippedCount;
    private String status;
    private Long durationMs;
    private String message;
    private LocalDateTime createdAt;
}
