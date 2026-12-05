-- ============================================================================
-- 智能简历分析与岗位推荐系统 数据库表结构 (MySQL 8.0, utf8mb4)
-- ============================================================================
CREATE DATABASE IF NOT EXISTS `resume_match_db`
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `resume_match_db`;

SET FOREIGN_KEY_CHECKS = 0;

-- 1. 企业表
DROP TABLE IF EXISTS `company`;
CREATE TABLE `company` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '企业ID',
  `name` VARCHAR(120) NOT NULL COMMENT '企业全称',
  `short_name` VARCHAR(60) NOT NULL COMMENT '企业简称',
  `industry` VARCHAR(80) NOT NULL COMMENT '所属行业',
  `company_type` VARCHAR(40) DEFAULT '民营' COMMENT '企业性质',
  `company_size` VARCHAR(40) DEFAULT '150-500人' COMMENT '企业规模',
  `city` VARCHAR(40) DEFAULT '广州' COMMENT '总部城市',
  `address` VARCHAR(255) DEFAULT '' COMMENT '详细地址',
  `logo_url` VARCHAR(255) DEFAULT '' COMMENT '企业Logo',
  `description` TEXT COMMENT '企业简介',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_company_city` (`city`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='企业信息表';

-- 2. 系统用户表
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username` VARCHAR(64) NOT NULL COMMENT '登录账号',
  `password_hash` VARCHAR(128) NOT NULL COMMENT 'BCrypt密码哈希',
  `role` VARCHAR(20) NOT NULL COMMENT '角色: STUDENT/HR/ADMIN',
  `real_name` VARCHAR(64) NOT NULL COMMENT '姓名/昵称',
  `phone` VARCHAR(32) DEFAULT '' COMMENT '手机号',
  `email` VARCHAR(120) DEFAULT '' COMMENT '邮箱',
  `avatar_url` VARCHAR(255) DEFAULT '' COMMENT '头像',
  `company_id` BIGINT DEFAULT NULL COMMENT 'HR所属企业ID',
  `hr_title` VARCHAR(64) DEFAULT '' COMMENT 'HR职位(如高级招聘经理)',
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 1正常 0禁用',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  KEY `idx_role_status` (`role`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户表';

-- 3. 标准技能词典表
DROP TABLE IF EXISTS `skill_dict`;
CREATE TABLE `skill_dict` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `canonical_name` VARCHAR(64) NOT NULL COMMENT '标准技能名',
  `category` VARCHAR(32) NOT NULL COMMENT '分类: BACKEND/FRONTEND/DATABASE/AI_DATA/DEVOPS/MOBILE/TESTING/PRODUCT/DESIGN/GENERAL',
  `description` VARCHAR(255) DEFAULT '' COMMENT '技能说明',
  `hot_weight` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '热门权重',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_canonical_name` (`canonical_name`),
  KEY `idx_category` (`category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='标准技能词典';

-- 4. 技能同义词/别名表
DROP TABLE IF EXISTS `skill_alias`;
CREATE TABLE `skill_alias` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `skill_id` BIGINT NOT NULL COMMENT '关联标准技能ID',
  `alias_name` VARCHAR(64) NOT NULL COMMENT '别名(统一小写匹配)',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_alias_name` (`alias_name`),
  KEY `idx_skill_id` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='技能同义词别名表';

-- 5. 简历异步解析任务表
DROP TABLE IF EXISTS `resume_parse_task`;
CREATE TABLE `resume_parse_task` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL COMMENT '所属学生用户ID',
  `resume_id` BIGINT DEFAULT NULL COMMENT '确认入库后关联的简历ID',
  `original_filename` VARCHAR(255) NOT NULL COMMENT '原始文件名',
  `stored_path` VARCHAR(512) NOT NULL COMMENT '服务端安全存储路径',
  `file_type` VARCHAR(20) NOT NULL COMMENT 'PDF/DOCX/IMAGE',
  `file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '文件字节数',
  `status` VARCHAR(32) NOT NULL DEFAULT 'UPLOADED' COMMENT 'UPLOADED/EXTRACTING/OCR_RUNNING/AI_PARSING/WAITING_CONFIRM/COMPLETED/FAILED',
  `progress` INT NOT NULL DEFAULT 0 COMMENT '进度0-100',
  `used_ocr` TINYINT NOT NULL DEFAULT 0 COMMENT '是否触发OCR',
  `ocr_confidence` DECIMAL(5,2) DEFAULT NULL COMMENT 'OCR置信度0-100',
  `raw_text` LONGTEXT COMMENT '提取的原始文本(仅内部使用不输出日志)',
  `desensitized_text` LONGTEXT COMMENT '脱敏后发送给大模型的文本',
  `desensitize_map_json` TEXT COMMENT '脱敏占位符回填映射JSON',
  `extracted_json` LONGTEXT COMMENT 'AI抽取并校验后的结构化草稿JSON',
  `warnings_json` TEXT COMMENT '低置信度或待人工确认字段提示JSON',
  `error_message` VARCHAR(512) DEFAULT '' COMMENT '失败原因',
  `model_used` VARCHAR(64) DEFAULT '' COMMENT '实际使用的模型/降级模式',
  `duration_ms` BIGINT DEFAULT 0 COMMENT '总耗时(毫秒)',
  `retry_count` INT NOT NULL DEFAULT 0 COMMENT '重试次数',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_task_user` (`user_id`, `created_at`),
  KEY `idx_task_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历异步解析任务表';

-- 6. 简历主表(人才画像载体)
DROP TABLE IF EXISTS `resume`;
CREATE TABLE `resume` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL COMMENT '所属学生用户ID',
  `title` VARCHAR(120) NOT NULL DEFAULT '我的简历' COMMENT '简历名称',
  `is_default` TINYINT NOT NULL DEFAULT 1 COMMENT '是否默认简历',
  `is_public` TINYINT NOT NULL DEFAULT 1 COMMENT '是否公开供HR检索',
  `parse_task_id` BIGINT DEFAULT NULL COMMENT '来源解析任务ID',
  `source_file_path` VARCHAR(512) DEFAULT '' COMMENT '原始简历文件路径',
  `source_file_name` VARCHAR(255) DEFAULT '' COMMENT '原始文件名',
  `source_file_type` VARCHAR(20) DEFAULT '' COMMENT 'PDF/DOCX/IMAGE',
  `candidate_name` VARCHAR(64) DEFAULT '' COMMENT '姓名',
  `gender` VARCHAR(16) DEFAULT '' COMMENT '性别',
  `age` INT DEFAULT NULL COMMENT '年龄',
  `phone` VARCHAR(32) DEFAULT '' COMMENT '联系电话',
  `email` VARCHAR(120) DEFAULT '' COMMENT '电子邮箱',
  `current_city` VARCHAR(40) DEFAULT '' COMMENT '所在城市',
  `highest_degree_level` INT NOT NULL DEFAULT 2 COMMENT '学历等级: 1大专 2本科 3硕士 4博士',
  `highest_degree_name` VARCHAR(32) DEFAULT '本科' COMMENT '学历名称',
  `graduation_year` INT DEFAULT NULL COMMENT '毕业年份',
  `total_exp_years` DECIMAL(4,1) NOT NULL DEFAULT 0.0 COMMENT '工作/实习年限',
  `expected_position` VARCHAR(100) DEFAULT '' COMMENT '期望岗位',
  `expected_city` VARCHAR(40) DEFAULT '广州' COMMENT '期望城市',
  `expected_salary_min` INT DEFAULT 6 COMMENT '期望最低月薪(K)',
  `expected_salary_max` INT DEFAULT 12 COMMENT '期望最高月薪(K)',
  `job_type` VARCHAR(20) NOT NULL DEFAULT 'CAMPUS' COMMENT '求职类型: CAMPUS校招/INTERN实习/FULLTIME社招',
  `self_summary` TEXT COMMENT '自我评价',
  `certificates_json` TEXT COMMENT '证书列表JSON',
  `semantic_tags_json` TEXT COMMENT 'AI与规则生成的语义标签JSON',
  `profile_summary` TEXT COMMENT '人才画像一句话摘要',
  `completeness_score` INT NOT NULL DEFAULT 0 COMMENT '简历完整度0-100',
  `content_hash` VARCHAR(64) DEFAULT '' COMMENT '画像内容SHA-256哈希',
  `embedding_json` LONGTEXT COMMENT 'bge-m3语义向量JSON',
  `embedding_model` VARCHAR(64) DEFAULT '' COMMENT '向量模型名称',
  `ai_model` VARCHAR(64) DEFAULT '' COMMENT '语义分析模型',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_resume_user` (`user_id`, `is_default`),
  KEY `idx_resume_public` (`is_public`, `highest_degree_level`, `expected_city`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历主表与人才画像';

-- 7. 教育经历表
DROP TABLE IF EXISTS `resume_education`;
CREATE TABLE `resume_education` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `resume_id` BIGINT NOT NULL,
  `school_name` VARCHAR(120) NOT NULL,
  `major` VARCHAR(100) DEFAULT '',
  `degree_level` INT NOT NULL DEFAULT 2,
  `degree_name` VARCHAR(32) DEFAULT '本科',
  `start_date` VARCHAR(20) DEFAULT '',
  `end_date` VARCHAR(20) DEFAULT '',
  `gpa_or_rank` VARCHAR(64) DEFAULT '',
  `description` TEXT,
  PRIMARY KEY (`id`),
  KEY `idx_edu_resume` (`resume_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历教育经历表';

-- 8. 工作/实习经历表
DROP TABLE IF EXISTS `resume_experience`;
CREATE TABLE `resume_experience` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `resume_id` BIGINT NOT NULL,
  `company_name` VARCHAR(120) NOT NULL,
  `job_title` VARCHAR(100) DEFAULT '',
  `industry` VARCHAR(80) DEFAULT '',
  `start_date` VARCHAR(20) DEFAULT '',
  `end_date` VARCHAR(20) DEFAULT '',
  `is_internship` TINYINT NOT NULL DEFAULT 1 COMMENT '1实习 0全职',
  `description` TEXT,
  PRIMARY KEY (`id`),
  KEY `idx_exp_resume` (`resume_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历工作实习经历表';

-- 9. 项目经历表
DROP TABLE IF EXISTS `resume_project`;
CREATE TABLE `resume_project` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `resume_id` BIGINT NOT NULL,
  `project_name` VARCHAR(150) NOT NULL,
  `role_name` VARCHAR(80) DEFAULT '',
  `tech_stack` VARCHAR(255) DEFAULT '',
  `start_date` VARCHAR(20) DEFAULT '',
  `end_date` VARCHAR(20) DEFAULT '',
  `description` TEXT,
  `achievements` TEXT,
  PRIMARY KEY (`id`),
  KEY `idx_proj_resume` (`resume_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历项目经历表';

-- 10. 简历技能关联表
DROP TABLE IF EXISTS `resume_skill`;
CREATE TABLE `resume_skill` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `resume_id` BIGINT NOT NULL,
  `skill_id` BIGINT DEFAULT NULL COMMENT '归一化后的标准技能ID',
  `raw_name` VARCHAR(64) NOT NULL COMMENT '简历原始技能写法',
  `normalized_name` VARCHAR(64) NOT NULL COMMENT '归一化后的标准技能名',
  `category` VARCHAR(32) DEFAULT 'GENERAL',
  `proficiency` VARCHAR(20) DEFAULT '熟悉' COMMENT '了解/熟悉/熟练/精通',
  `weight` DECIMAL(4,2) NOT NULL DEFAULT 1.00,
  PRIMARY KEY (`id`),
  KEY `idx_rskill_resume` (`resume_id`),
  KEY `idx_rskill_norm` (`normalized_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历归一化技能表';

-- 11. 岗位表
DROP TABLE IF EXISTS `job`;
CREATE TABLE `job` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `company_id` BIGINT NOT NULL,
  `hr_user_id` BIGINT NOT NULL,
  `title` VARCHAR(120) NOT NULL COMMENT '岗位名称',
  `job_type` VARCHAR(20) NOT NULL DEFAULT 'CAMPUS' COMMENT 'CAMPUS校招/INTERN实习/FULLTIME社招',
  `category` VARCHAR(40) NOT NULL DEFAULT '后端开发' COMMENT '职能分类',
  `city` VARCHAR(40) NOT NULL DEFAULT '广州',
  `district` VARCHAR(40) DEFAULT '',
  `address` VARCHAR(255) DEFAULT '',
  `salary_min` INT NOT NULL DEFAULT 8 COMMENT '最低月薪(K)',
  `salary_max` INT NOT NULL DEFAULT 15 COMMENT '最高月薪(K)',
  `salary_months` INT NOT NULL DEFAULT 13 COMMENT '薪资月数(如13薪/14薪)',
  `degree_level` INT NOT NULL DEFAULT 2 COMMENT '最低学历: 1大专 2本科 3硕士 4博士',
  `degree_name` VARCHAR(32) NOT NULL DEFAULT '本科',
  `exp_min_years` INT NOT NULL DEFAULT 0 COMMENT '最低年限要求',
  `exp_max_years` INT NOT NULL DEFAULT 3 COMMENT '最高年限建议',
  `exp_label` VARCHAR(32) NOT NULL DEFAULT '应届/校招',
  `welfare_tags_json` TEXT COMMENT '福利标签JSON',
  `description` LONGTEXT COMMENT '岗位职责',
  `requirements` LONGTEXT COMMENT '任职要求',
  `semantic_tags_json` TEXT COMMENT '岗位语义标签JSON',
  `status` VARCHAR(24) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PENDING_REVIEW/PUBLISHED/REJECTED/OFFLINE',
  `reject_reason` VARCHAR(255) DEFAULT '',
  `content_hash` VARCHAR(64) DEFAULT '',
  `embedding_json` LONGTEXT COMMENT 'bge-m3岗位向量JSON',
  `embedding_model` VARCHAR(64) DEFAULT '',
  `view_count` INT NOT NULL DEFAULT 0,
  `apply_count` INT NOT NULL DEFAULT 0,
  `published_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_job_status_city` (`status`, `city`, `job_type`),
  KEY `idx_job_hr` (`hr_user_id`),
  KEY `idx_job_category` (`category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='企业岗位表';

-- 12. 岗位技能要求表
DROP TABLE IF EXISTS `job_skill`;
CREATE TABLE `job_skill` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `job_id` BIGINT NOT NULL,
  `skill_id` BIGINT DEFAULT NULL,
  `raw_name` VARCHAR(64) NOT NULL,
  `normalized_name` VARCHAR(64) NOT NULL,
  `requirement_type` VARCHAR(20) NOT NULL DEFAULT 'REQUIRED' COMMENT 'REQUIRED必需/PREFERRED加分',
  `weight` DECIMAL(4,2) NOT NULL DEFAULT 1.00,
  PRIMARY KEY (`id`),
  KEY `idx_jskill_job` (`job_id`),
  KEY `idx_jskill_norm` (`normalized_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='岗位技能要求表';

-- 13. 人岗匹配结果缓存表
DROP TABLE IF EXISTS `match_result`;
CREATE TABLE `match_result` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `resume_id` BIGINT NOT NULL,
  `job_id` BIGINT NOT NULL,
  `resume_hash` VARCHAR(64) DEFAULT '',
  `job_hash` VARCHAR(64) DEFAULT '',
  `total_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `semantic_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `skill_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `experience_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `education_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `city_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `salary_score` DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  `constraint_penalty` DECIMAL(4,2) NOT NULL DEFAULT 1.00,
  `constraint_warnings_json` TEXT,
  `matched_skills_json` TEXT,
  `missing_skills_json` TEXT,
  `rule_summary` TEXT,
  `ai_explanation` TEXT,
  `ai_model` VARCHAR(64) DEFAULT '',
  `degraded` TINYINT NOT NULL DEFAULT 0,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_match_resume_job` (`resume_id`, `job_id`),
  KEY `idx_match_job_score` (`job_id`, `total_score`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='人岗匹配评分与解释表';

-- 14. 面向目标岗位的简历完善建议表
DROP TABLE IF EXISTS `resume_advice`;
CREATE TABLE `resume_advice` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `resume_id` BIGINT NOT NULL,
  `job_id` BIGINT NOT NULL,
  `resume_hash` VARCHAR(64) DEFAULT '',
  `job_hash` VARCHAR(64) DEFAULT '',
  `missing_keywords_json` TEXT COMMENT '缺失关键词JSON',
  `skill_gap_analysis` TEXT COMMENT '技能差距分析',
  `star_rewrites_json` LONGTEXT COMMENT '项目STAR改写前后对比JSON',
  `overall_advice` TEXT COMMENT '整体投递优化建议',
  `ai_model` VARCHAR(64) DEFAULT '',
  `degraded` TINYINT NOT NULL DEFAULT 0,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_advice_resume_job` (`resume_id`, `job_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='目标岗位简历完善建议表';

-- 15. 简历投递与面试状态表
DROP TABLE IF EXISTS `job_application`;
CREATE TABLE `job_application` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `job_id` BIGINT NOT NULL,
  `resume_id` BIGINT NOT NULL,
  `student_user_id` BIGINT NOT NULL,
  `hr_user_id` BIGINT NOT NULL,
  `match_score_snapshot` DECIMAL(5,2) DEFAULT NULL,
  `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待筛选/SCREENED初筛通过/INTERVIEW邀请面试/OFFER录用/REJECTED不合适',
  `interview_time` DATETIME DEFAULT NULL,
  `interview_location` VARCHAR(255) DEFAULT '',
  `interview_note` VARCHAR(512) DEFAULT '',
  `student_confirm_status` VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/CONFIRMED/RESCHEDULE',
  `hr_remark` VARCHAR(512) DEFAULT '',
  `timeline_json` TEXT COMMENT '状态流转时间线JSON',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_apply_job_student` (`job_id`, `student_user_id`),
  KEY `idx_apply_hr` (`hr_user_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='投递与面试跟踪表';

-- 16. 用户推荐行为反馈表(收藏/浏览/不感兴趣)
DROP TABLE IF EXISTS `user_job_behavior`;
CREATE TABLE `user_job_behavior` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `job_id` BIGINT NOT NULL,
  `action` VARCHAR(20) NOT NULL COMMENT 'VIEW/FAVORITE/APPLY/DISLIKE',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_behavior` (`user_id`, `job_id`, `action`),
  KEY `idx_behavior_user` (`user_id`, `action`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户岗位行为反馈表';

-- 17. 系统动态配置表(权重调整 + AI降级开关)
DROP TABLE IF EXISTS `sys_config`;
CREATE TABLE `sys_config` (
  `config_key` VARCHAR(64) NOT NULL,
  `config_value` VARCHAR(255) NOT NULL,
  `description` VARCHAR(255) DEFAULT '',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统可配置参数表';

SET FOREIGN_KEY_CHECKS = 1;

-- 默认系统配置
INSERT INTO `sys_config` (`config_key`, `config_value`, `description`) VALUES
('match.weight.semantic', '0.35', '语义相似度权重'),
('match.weight.skill', '0.35', '技能匹配权重'),
('match.weight.experience', '0.15', '经历相关性权重'),
('match.weight.education', '0.08', '学历匹配权重'),
('match.weight.city', '0.04', '城市匹配权重'),
('match.weight.salary', '0.03', '薪资匹配权重'),
('ai.mock_failure', 'false', '模拟AI故障开关(用于答辩演示规则降级)'),
('ai.provider', 'deepseek', '当前对话AI提供方: deepseek / ollama');
