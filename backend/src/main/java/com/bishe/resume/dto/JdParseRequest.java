package com.bishe.resume.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class JdParseRequest {
    @NotBlank(message = "请先粘贴岗位 JD 原文")
    private String rawText;
}
