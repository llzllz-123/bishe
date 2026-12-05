package com.bishe.resume.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MatchExplainRequest {
    @NotNull(message = "resumeId不能为空")
    private Long resumeId;
    @NotNull(message = "jobId不能为空")
    private Long jobId;
    private boolean forceRefresh = false;
}
