package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("resume_experience")
public class ResumeExperience {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resumeId;
    private String companyName;
    private String jobTitle;
    private String industry;
    private String startDate;
    private String endDate;
    private Integer isInternship;
    private String description;
}
