package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("resume_project")
public class ResumeProject {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resumeId;
    private String projectName;
    private String roleName;
    private String techStack;
    private String startDate;
    private String endDate;
    private String description;
    private String achievements;
}
