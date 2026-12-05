package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("job_application")
public class JobApplication {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long jobId;
    private Long resumeId;
    private Long studentUserId;
    private Long hrUserId;
    private BigDecimal matchScoreSnapshot;
    private String status;
    private LocalDateTime interviewTime;
    private String interviewLocation;
    private String interviewNote;
    private String studentConfirmStatus;
    private String hrRemark;
    private String timelineJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
