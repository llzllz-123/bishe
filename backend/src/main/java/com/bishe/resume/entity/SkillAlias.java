package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("skill_alias")
public class SkillAlias {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long skillId;
    private String aliasName;
    private LocalDateTime createdAt;
}
