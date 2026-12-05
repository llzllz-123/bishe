package com.bishe.resume.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class SkillDictRequest {
    @NotBlank(message = "标准技能名不能为空")
    private String canonicalName;
    @NotBlank(message = "分类不能为空")
    private String category;
    private String description;
    private BigDecimal hotWeight = BigDecimal.ONE;
    private List<String> aliases = new ArrayList<>();
}
