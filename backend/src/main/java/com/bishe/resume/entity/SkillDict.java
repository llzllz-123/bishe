package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("skill_dict")
public class SkillDict {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String canonicalName;
    private String category;
    private String description;
    private BigDecimal hotWeight;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
