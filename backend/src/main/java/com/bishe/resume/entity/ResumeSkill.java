package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("resume_skill")
public class ResumeSkill {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resumeId;
    private Long skillId;
    private String rawName;
    private String normalizedName;
    private String category;
    private String proficiency;
    private BigDecimal weight;
}
