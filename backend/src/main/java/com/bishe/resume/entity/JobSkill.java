package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("job_skill")
public class JobSkill {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long jobId;
    private Long skillId;
    private String rawName;
    private String normalizedName;
    private String requirementType;
    private BigDecimal weight;
}
