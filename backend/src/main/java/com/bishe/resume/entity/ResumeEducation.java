package com.bishe.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("resume_education")
public class ResumeEducation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resumeId;
    private String schoolName;
    private String major;
    private Integer degreeLevel;
    private String degreeName;
    private String startDate;
    private String endDate;
    private String gpaOrRank;
    private String description;
}
