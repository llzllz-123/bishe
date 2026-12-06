-- ============================================================================
-- 智能简历分析与岗位推荐系统 — 全行业升级与联网实时同步迁移脚本 (幂等可重复执行)
-- 1. 新增 job_category (15 大行业 × 85 二级职能树) 与 job_sync_log (联网同步日志表)
-- 2. job 表扩展 category_group / source_platform / external_id / source_url / synced_at
-- 3. 扩展 skill_dict & skill_alias 至全行业 260+ 标准技能词典
-- 4. 扩充全行业企业、40+ 跨行业高质量岗位（覆盖全部 15 大行业）与 2 个非 IT 示范学生简历
-- ============================================================================
USE `resume_match_db`;

-- 1. 全行业二级职业分类树表
CREATE TABLE IF NOT EXISTS `job_category` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `parent_id` BIGINT NOT NULL DEFAULT 0 COMMENT '父级ID, 0为一级行业大类',
  `level` TINYINT NOT NULL DEFAULT 1 COMMENT '1=行业大类 2=二级职能',
  `name` VARCHAR(64) NOT NULL COMMENT '分类名称',
  `code` VARCHAR(48) NOT NULL COMMENT '分类编码',
  `sort_order` INT NOT NULL DEFAULT 100 COMMENT '排序号',
  `search_keywords` VARCHAR(255) DEFAULT '' COMMENT '双语联网检索关键词提示',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cat_code` (`code`),
  KEY `idx_cat_parent` (`parent_id`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='全行业二级职业分类表';

-- 2. 联网岗位同步执行日志表
CREATE TABLE IF NOT EXISTS `job_sync_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `trigger_type` VARCHAR(24) NOT NULL COMMENT 'SCHEDULED定时 / ADMIN_MANUAL手动 / RESUME_INTENT简历触发',
  `source_platform` VARCHAR(64) NOT NULL COMMENT '来源平台(V2EX/REMOTIVE/JOBICY/ALL)',
  `query_keyword` VARCHAR(128) DEFAULT '' COMMENT '检索词或简历意向',
  `category_group` VARCHAR(64) DEFAULT '' COMMENT '目标行业大类',
  `fetched_count` INT NOT NULL DEFAULT 0,
  `inserted_count` INT NOT NULL DEFAULT 0,
  `updated_count` INT NOT NULL DEFAULT 0,
  `skipped_count` INT NOT NULL DEFAULT 0,
  `status` VARCHAR(20) NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS / PARTIAL / FAILED',
  `duration_ms` BIGINT NOT NULL DEFAULT 0,
  `message` VARCHAR(512) DEFAULT '',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_sync_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='联网岗位同步日志表';

-- 3. 幂等扩展 job 表字段
DROP PROCEDURE IF EXISTS `upgrade_job_table_for_full_industry`;
DELIMITER //
CREATE PROCEDURE `upgrade_job_table_for_full_industry`()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND COLUMN_NAME = 'category_group') THEN
    ALTER TABLE `job` ADD COLUMN `category_group` VARCHAR(64) NOT NULL DEFAULT '互联网与IT技术' COMMENT '一级行业大类' AFTER `job_type`;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND COLUMN_NAME = 'source_platform') THEN
    ALTER TABLE `job` ADD COLUMN `source_platform` VARCHAR(32) NOT NULL DEFAULT 'LOCAL' COMMENT '来源: LOCAL/V2EX/REMOTIVE/JOBICY/CUSTOM' AFTER `status`;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND COLUMN_NAME = 'external_id') THEN
    ALTER TABLE `job` ADD COLUMN `external_id` VARCHAR(128) DEFAULT '' COMMENT '外部平台唯一ID(去重)' AFTER `source_platform`;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND COLUMN_NAME = 'source_url') THEN
    ALTER TABLE `job` ADD COLUMN `source_url` VARCHAR(512) DEFAULT '' COMMENT '外部招聘原文链接' AFTER `external_id`;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND COLUMN_NAME = 'synced_at') THEN
    ALTER TABLE `job` ADD COLUMN `synced_at` DATETIME DEFAULT NULL COMMENT '最近联网同步时间' AFTER `source_url`;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND INDEX_NAME = 'idx_job_cat_group') THEN
    ALTER TABLE `job` ADD INDEX `idx_job_cat_group` (`status`, `category_group`, `category`);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'job' AND INDEX_NAME = 'idx_job_source_ext') THEN
    ALTER TABLE `job` ADD INDEX `idx_job_source_ext` (`source_platform`, `external_id`);
  END IF;
END //
DELIMITER ;
CALL `upgrade_job_table_for_full_industry`();
DROP PROCEDURE IF EXISTS `upgrade_job_table_for_full_industry`;

-- 联网同步动态配置
INSERT IGNORE INTO `sys_config` (`config_key`, `config_value`, `description`) VALUES
('sync.auto_enabled', 'true', '是否启用后台定时联网同步公开岗位源'),
('sync.sources', 'V2EX,REMOTIVE,JOBICY', '启用的公开招聘同步源列表');

-- 4. 初始化 15 个一级全行业大类 × 85 个二级职能分类
INSERT INTO `job_category` (`id`, `parent_id`, `level`, `name`, `code`, `sort_order`, `search_keywords`) VALUES
(1, 0, 1, '互联网与IT技术', 'TECH', 10, 'software developer engineer backend frontend ai data qa devops'),
(2, 0, 1, '产品与项目管理', 'PRODUCT', 20, 'product manager project manager pmo agile'),
(3, 0, 1, '运营与电商新媒体', 'OPERATION', 30, 'operations ecommerce social media community growth'),
(4, 0, 1, '视觉与创意设计', 'DESIGN', 40, 'ui ux design graphic video creative'),
(5, 0, 1, '电子硬件与半导体', 'HARDWARE', 50, 'embedded hardware chip fpga iot firmware'),
(6, 0, 1, '金融投资与风控', 'FINANCE', 60, 'finance investment banking risk analyst quant'),
(7, 0, 1, '财务审计与税务', 'ACCOUNTING', 70, 'accounting audit tax financial analyst cpa'),
(8, 0, 1, '人力资源与行政', 'HR_ADMIN', 80, 'human resources recruiting hrbp admin'),
(9, 0, 1, '销售商务与客服', 'SALES', 90, 'sales business development account executive customer success support'),
(10, 0, 1, '市场公关与广告', 'MARKETING', 100, 'marketing brand pr growth seo sem copywriting'),
(11, 0, 1, '生产制造与机械电气', 'MANUFACTURING', 110, 'mechanical electrical automation manufacturing qa qc'),
(12, 0, 1, '供应链采购与物流', 'SUPPLY_CHAIN', 120, 'supply chain procurement logistics warehouse'),
(13, 0, 1, '医疗护理与生物制药', 'MEDICAL', 130, 'healthcare medical pharma clinical biotech'),
(14, 0, 1, '教育培训与科研', 'EDUCATION', 140, 'education teacher training research tutor'),
(15, 0, 1, '法务咨询与建筑传媒', 'PRO_SERVICES', 150, 'legal consulting architecture media journalism retail')
ON DUPLICATE KEY UPDATE `name`=VALUES(`name`), `search_keywords`=VALUES(`search_keywords`), `sort_order`=VALUES(`sort_order`);

INSERT INTO `job_category` (`id`, `parent_id`, `level`, `name`, `code`, `sort_order`, `search_keywords`) VALUES
-- 1. 互联网与IT技术
(101, 1, 2, '后端开发', 'TECH_BACKEND', 101, 'java python golang backend spring microservices'),
(102, 1, 2, '前端开发', 'TECH_FRONTEND', 102, 'frontend vue react typescript javascript web'),
(103, 1, 2, '算法与AI', 'TECH_AI', 103, 'ai llm nlp machine learning deep learning algorithm'),
(104, 1, 2, '数据分析', 'TECH_DATA', 104, 'data analyst bi sql python spark big data'),
(105, 1, 2, '软件测试', 'TECH_QA', 105, 'qa testing automation pytest selenium'),
(106, 1, 2, '运维与安全', 'TECH_DEVOPS', 106, 'devops sre cybersecurity cloud linux kubernetes'),
(107, 1, 2, '移动开发', 'TECH_MOBILE', 107, 'android ios flutter mobile harmonyos'),
(108, 1, 2, '架构与云计算', 'TECH_CLOUD', 108, 'architect cloud aws distributed system'),
-- 2. 产品与项目管理
(109, 2, 2, '产品经理', 'PROD_PM', 201, 'product manager prd'),
(110, 2, 2, 'AI产品经理', 'PROD_AI_PM', 202, 'ai product manager llm agent'),
(111, 2, 2, '数据产品经理', 'PROD_DATA_PM', 203, 'data product manager bi'),
(112, 2, 2, '项目经理/PMO', 'PROD_PMO', 204, 'project manager pmo scrum agile'),
(113, 2, 2, '产品助理/实习', 'PROD_ASSIST', 205, 'associate product manager intern'),
-- 3. 运营与电商新媒体
(114, 3, 2, '新媒体运营', 'OPS_SOCIAL', 301, 'social media content marketing'),
(115, 3, 2, '电商运营', 'OPS_ECOM', 302, 'ecommerce store operations'),
(116, 3, 2, '跨境电商运营', 'OPS_CROSSBORDER', 303, 'amazon cross border ecommerce tiktok'),
(117, 3, 2, '用户与社群运营', 'OPS_COMMUNITY', 304, 'community user growth retention'),
(118, 3, 2, '活动运营', 'OPS_CAMPAIGN', 305, 'campaign event operations'),
(119, 3, 2, '内容与直播运营', 'OPS_CONTENT', 306, 'content operations live streaming'),
-- 4. 视觉与创意设计
(120, 4, 2, 'UI/UX设计', 'DES_UIUX', 401, 'ui ux product designer figma'),
(121, 4, 2, '平面与视觉设计', 'DES_GRAPHIC', 402, 'graphic visual designer photoshop'),
(122, 4, 2, '品牌设计', 'DES_BRAND', 403, 'brand identity designer'),
(123, 4, 2, '工业与产品设计', 'DES_INDUSTRIAL', 404, 'industrial design'),
(124, 4, 2, '视频剪辑与后期', 'DES_VIDEO', 405, 'video editor motion premiere'),
(125, 4, 2, '3D与动效设计', 'DES_3D', 406, '3d artist blender c4d motion'),
-- 5. 电子硬件与半导体
(126, 5, 2, '嵌入式开发', 'HW_EMBEDDED', 501, 'embedded firmware c c++ stm32 rtos'),
(127, 5, 2, '硬件工程师', 'HW_ENGINEER', 502, 'hardware pcb circuit electronics'),
(128, 5, 2, '芯片/IC设计', 'HW_IC', 503, 'ic design semiconductor asic verilog'),
(129, 5, 2, 'FPGA/射频工程', 'HW_FPGA', 504, 'fpga rf engineer'),
(130, 5, 2, '物联网工程', 'HW_IOT', 505, 'iot hardware smart device'),
-- 6. 金融投资与风控
(131, 6, 2, '行业研究与分析', 'FIN_RESEARCH', 601, 'equity research financial analyst'),
(132, 6, 2, '量化与金融工程', 'FIN_QUANT', 602, 'quantitative researcher fintech'),
(133, 6, 2, '银行客户经理', 'FIN_BANK', 603, 'banking relationship manager wealth'),
(134, 6, 2, '风控与合规审核', 'FIN_RISK', 604, 'risk management compliance credit'),
(135, 6, 2, '证券与基金业务', 'FIN_FUND', 605, 'securities fund investment'),
(136, 6, 2, '保险精算', 'FIN_ACTUARY', 606, 'actuary insurance underwriting'),
-- 7. 财务审计与税务
(137, 7, 2, '会计与总账', 'ACC_GL', 701, 'accountant general ledger bookkeeping'),
(138, 7, 2, '财务分析与BP', 'ACC_FPNA', 702, 'fp&a financial analyst finance bp'),
(139, 7, 2, '审计专员/经理', 'ACC_AUDIT', 703, 'internal audit external audit cpa'),
(140, 7, 2, '税务筹划', 'ACC_TAX', 704, 'tax specialist compliance'),
(141, 7, 2, '出纳与资金管理', 'ACC_TREASURY', 705, 'treasury cashier finance'),
-- 8. 人力资源与行政
(142, 8, 2, '招聘与猎头', 'HR_RECRUIT', 801, 'recruiter talent acquisition'),
(143, 8, 2, 'HRBP', 'HR_BP', 802, 'hrbp human resources business partner'),
(144, 8, 2, '薪酬绩效', 'HR_COMP', 803, 'compensation benefits payroll'),
(145, 8, 2, '培训与发展(TD/OD)', 'HR_TD', 804, 'learning development training od'),
(146, 8, 2, '员工关系', 'HR_ER', 805, 'employee relations hr'),
(147, 8, 2, '行政与总裁助理', 'HR_ADMIN_EXEC', 806, 'executive assistant office administration'),
-- 9. 销售商务与客服
(148, 9, 2, '大客户销售(KA)', 'SAL_KA', 901, 'enterprise account executive sales'),
(149, 9, 2, '渠道与区域销售', 'SAL_CHANNEL', 902, 'channel sales territory manager'),
(150, 9, 2, '商务拓展(BD)', 'SAL_BD', 903, 'business development partnership'),
(151, 9, 2, '售前技术支持', 'SAL_PRESALES', 904, 'solutions engineer presales'),
(152, 9, 2, '客户成功(CSM)', 'SAL_CSM', 905, 'customer success manager'),
(153, 9, 2, '客服专员/主管', 'SAL_SUPPORT', 906, 'customer support service'),
-- 10. 市场公关与广告
(154, 10, 2, '市场推广与投放', 'MKT_GROWTH', 1001, 'performance marketing paid media growth'),
(155, 10, 2, '品牌与公关(PR)', 'MKT_PR', 1002, 'brand marketing public relations'),
(156, 10, 2, '活动策划', 'MKT_EVENT', 1003, 'event marketing planner'),
(157, 10, 2, '内容文案策划', 'MKT_COPY', 1004, 'copywriter content strategist'),
(158, 10, 2, 'SEO/SEM优化', 'MKT_SEO', 1005, 'seo sem digital marketing'),
(159, 10, 2, '市场调研', 'MKT_RESEARCH', 1006, 'market research consumer insights'),
-- 11. 生产制造与机械电气
(160, 11, 2, '机械结构工程师', 'MFG_MECH', 1101, 'mechanical design engineer cad solidworks'),
(161, 11, 2, '电气与PLC自动化', 'MFG_ELEC', 1102, 'electrical automation plc engineer'),
(162, 11, 2, '工艺与IE工程师', 'MFG_IE', 1103, 'industrial process engineer lean'),
(163, 11, 2, '质量管理(QA/QC)', 'MFG_QA', 1104, 'quality assurance iso9001 manufacturing'),
(164, 11, 2, '新能源汽车研发', 'MFG_EV', 1105, 'automotive ev battery powertrain'),
(165, 11, 2, '生产管理', 'MFG_PROD', 1106, 'production manager manufacturing'),
-- 12. 供应链采购与物流
(166, 12, 2, '采购专员/经理', 'SCM_PROC', 1201, 'procurement buyer sourcing'),
(167, 12, 2, '供应链管理(SCM)', 'SCM_MGT', 1202, 'supply chain manager'),
(168, 12, 2, '仓储与物流运营', 'SCM_LOG', 1203, 'logistics warehouse operations'),
(169, 12, 2, '外贸跟单/报关', 'SCM_TRADE', 1204, 'international trade export customs'),
(170, 12, 2, '计划与物控(PMC)', 'SCM_PMC', 1205, 'production planning inventory pmc'),
-- 13. 医疗护理与生物制药
(171, 13, 2, '临床研究(CRA/CRC)', 'MED_CRA', 1301, 'clinical research associate cra crc'),
(172, 13, 2, '生物医药研发', 'MED_BIOTECH', 1302, 'biotech pharmaceutical research scientist'),
(173, 13, 2, '医疗器械研发/注册', 'MED_DEVICE', 1303, 'medical device regulatory'),
(174, 13, 2, '医药代表/学术推广', 'MED_REP', 1304, 'medical sales pharma representative'),
(175, 13, 2, '临床医生/护理', 'MED_NURSE', 1305, 'healthcare nurse physician clinical'),
(176, 13, 2, '药剂与医学检验', 'MED_PHARM', 1306, 'pharmacist medical laboratory'),
-- 14. 教育培训与科研
(177, 14, 2, '学科教师', 'EDU_TEACH', 1401, 'teacher educator instructor'),
(178, 14, 2, '职业/编程讲师', 'EDU_TRAINER', 1402, 'technical trainer coding instructor'),
(179, 14, 2, '课程顾问与教务', 'EDU_ADVISOR', 1403, 'academic advisor education consultant'),
(180, 14, 2, '教研与教材研发', 'EDU_CURRICULUM', 1404, 'curriculum designer instructional'),
(181, 14, 2, '高校科研助理', 'EDU_RESEARCH', 1405, 'research assistant laboratory'),
-- 15. 法务咨询与建筑传媒
(182, 15, 2, '企业法务与合规', 'PRO_LEGAL', 1501, 'legal counsel compliance contract'),
(183, 15, 2, '管理与战略咨询', 'PRO_CONSULT', 1502, 'management strategy consultant'),
(184, 15, 2, '建筑与工程造价', 'PRO_ARCH', 1503, 'civil architecture bim cost engineer'),
(185, 15, 2, '传媒编导与服务管理', 'PRO_MEDIA', 1504, 'media journalism hospitality retail')
ON DUPLICATE KEY UPDATE `name`=VALUES(`name`), `search_keywords`=VALUES(`search_keywords`), `parent_id`=VALUES(`parent_id`);

-- 5. 回填原有 24 个岗位的一级行业大类，确保准确对齐二级分类树
UPDATE `job` SET `category_group` = '互联网与IT技术' WHERE `category` IN ('后端开发','前端开发','算法与AI','数据分析','软件测试','运维与安全','移动开发');
UPDATE `job` SET `category_group` = '产品与项目管理' WHERE `category` = '产品经理';
UPDATE `job` SET `category_group` = '视觉与创意设计', `category` = 'UI/UX设计' WHERE `category` = '设计';
UPDATE `job` SET `category_group` = '电子硬件与半导体', `category` = '嵌入式开发' WHERE `id` = 24;

-- 6. 扩展全行业标准技能词典 (140+ 新技能，覆盖财务/金融/HR/运营/销售/市场/硬件/制造/供应链/医疗/教育/法务/传媒建筑)
INSERT IGNORE INTO `skill_dict` (`id`, `canonical_name`, `category`, `description`, `hot_weight`) VALUES
-- ACCOUNTING 财务审计与税务
(120, '会计核算', 'ACCOUNTING', '企业全盘账务处理与会计准则', 1.25),
(121, '总账管理', 'ACCOUNTING', '总账报表、关账结转与往来核对', 1.15),
(122, '财务分析', 'ACCOUNTING', '经营分析、预算差异与毛利拆解', 1.25),
(123, '成本会计', 'ACCOUNTING', '标准成本核算与成本控制', 1.10),
(124, '纳税申报', 'ACCOUNTING', '增值税/企业所得税申报与税务合规', 1.20),
(125, '审计实务', 'ACCOUNTING', '内部审计、年度财务审计与底稿编制', 1.20),
(126, 'CPA', 'ACCOUNTING', '注册会计师资格与专业能力', 1.30),
(127, '初级会计师', 'ACCOUNTING', '初级会计专业技术资格', 1.10),
(128, '中级会计师', 'ACCOUNTING', '中级会计专业技术资格', 1.20),
(129, '用友', 'ACCOUNTING', '用友 U8/NC/YonSuite 财务软件', 1.15),
(130, '金蝶', 'ACCOUNTING', '金蝶云星空/K3 财务ERP软件', 1.15),
(131, 'SAP FICO', 'ACCOUNTING', 'SAP 财务会计与管理会计模块', 1.20),
(132, 'ERP', 'ACCOUNTING', '企业资源计划系统操作与管理', 1.15),
(133, '预算管理', 'ACCOUNTING', '全面预算编制、执行跟踪与滚动预测', 1.15),
(134, '财务报表', 'ACCOUNTING', '三大财务报表编制与合并报表', 1.20),
-- FINANCE 金融投资与风控
(135, '行业研究', 'FINANCE', '产业链研究、竞争格局与研报撰写', 1.20),
(136, '财务建模', 'FINANCE', '三表联动与 DCF/可比公司估值建模', 1.25),
(137, '量化交易', 'FINANCE', '多因子选股、策略回测与金融工程', 1.20),
(138, '风险控制', 'FINANCE', '信贷风控、评分卡建模与反欺诈策略', 1.25),
(139, '信贷审批', 'FINANCE', '企业与零售授信调查及贷后管理', 1.10),
(140, '基金从业资格', 'FINANCE', '基金从业资格认证与合规知识', 1.05),
(141, '证券从业资格', 'FINANCE', '证券市场基础知识与合规认证', 1.05),
(142, 'CFA', 'FINANCE', '特许金融分析师知识体系', 1.25),
(143, 'FRM', 'FINANCE', '金融风险管理师知识体系', 1.20),
(144, 'Wind', 'FINANCE', '万得金融数据终端与宏观数据提取', 1.15),
(145, '保险精算', 'FINANCE', '精算定价、准备金评估与生命表建模', 1.15),
-- HR_ADMIN 人力资源与行政
(146, '招聘面试', 'HR_ADMIN', '简历筛选、结构化面试与人才测评', 1.25),
(147, 'HRBP', 'HR_ADMIN', '业务人力资源合作伙伴与组织诊断', 1.25),
(148, '薪酬绩效', 'HR_ADMIN', '薪酬体系设计、算薪与绩效考核', 1.20),
(149, '员工关系', 'HR_ADMIN', '入转调离管理、劳动争议预防与企业文化', 1.15),
(150, '劳动法', 'HR_ADMIN', '劳动合同法与用工合规风险防控', 1.20),
(151, '培训开发', 'HR_ADMIN', '企业培训体系搭建与课程运营', 1.10),
(152, 'OD组织发展', 'HR_ADMIN', '组织架构优化、人才盘点与胜任力模型', 1.15),
(153, '社保公积金', 'HR_ADMIN', '五险一金核算申报与政策实操', 1.10),
(154, '行政管理', 'HR_ADMIN', '办公资产、采购后勤、会务与制度建设', 1.10),
(155, '公文写作', 'HR_ADMIN', '企业公文、纪要与高管汇报材料撰写', 1.10),
(156, 'OKR/KPI', 'HR_ADMIN', '目标与关键成果及关键绩效指标管理', 1.10),
-- OPERATION 运营与电商新媒体
(157, '新媒体运营', 'OPERATION', '多平台矩阵内容运营与粉丝增长', 1.25),
(158, '小红书运营', 'OPERATION', '小红书种草笔记、爆文拆解与KOC投放', 1.20),
(159, '抖音运营', 'OPERATION', '抖音短视频策划、账号起号与流量变现', 1.20),
(160, '公众号运营', 'OPERATION', '微信公众号排版、选题与私域转化', 1.10),
(161, '社群运营', 'OPERATION', '企微私域搭建、用户分层与促活留存', 1.15),
(162, '用户增长', 'OPERATION', 'AARRR 漏斗分析、拉新裂变与留存优化', 1.20),
(163, '电商运营', 'OPERATION', '店铺上架、直通车/引力魔方与转化率优化', 1.25),
(164, '跨境电商', 'OPERATION', '跨境平台选品、站内外推广与海外仓运营', 1.25),
(165, '亚马逊运营', 'OPERATION', 'Amazon Listing SEO、FBA 与 PPC 广告', 1.25),
(166, 'TikTok运营', 'OPERATION', 'TikTok Shop 短视频带货与海外达人建联', 1.20),
(167, '直播运营', 'OPERATION', '直播间脚本策划、场控投流与复盘转化', 1.15),
(168, '活动运营', 'OPERATION', '大促玩法设计、资源协同与ROI复盘', 1.15),
-- SALES 销售商务与客服
(169, '大客户销售', 'SALES', 'B2B 政企大客户开拓与长周期成单', 1.25),
(170, '商务拓展BD', 'SALES', '异业合作、渠道签约与生态资源整合', 1.20),
(171, '商务谈判', 'SALES', '报价策略、异议处理与合同条款谈判', 1.20),
(172, '客户成功CSM', 'SALES', 'SaaS 客户上线交付、续费与增购管理', 1.20),
(173, '售前技术支持', 'SALES', '解决方案宣讲、POC演示与标书编写', 1.20),
(174, '招投标', 'SALES', '标书制作、控标分析与商务应答', 1.15),
(175, 'CRM', 'SALES', 'Salesforce/纷享销客等客户生命周期管理', 1.15),
(176, '渠道销售', 'SALES', '代理商招募、赋能与区域业绩达成', 1.15),
(177, '客户服务', 'SALES', '工单处理、客诉化解与满意度管理', 1.05),
-- MARKETING 市场公关与广告
(178, '品牌推广', 'MARKETING', '品牌定位、传播战役与视觉调性管理', 1.20),
(179, '公关PR', 'MARKETING', '媒体关系维护、新闻通稿与危机公关', 1.15),
(180, '信息流投放', 'MARKETING', '巨量引擎/腾讯广告/小红书聚光投放优化', 1.25),
(181, 'SEO/SEM', 'MARKETING', '搜索引擎优化与关键词竞价推广', 1.15),
(182, '活动策划', 'MARKETING', '线上线下发布会、展会与品牌活动执行', 1.15),
(183, '文案策划', 'MARKETING', '品牌文案、广告创意与转化详情页撰写', 1.15),
(184, '市场调研', 'MARKETING', '竞品分析、用户访谈与问卷定量洞察', 1.15),
(185, 'KOL投放', 'MARKETING', '达人筛选、媒介采买与转化归因分析', 1.15),
-- HARDWARE 电子硬件与半导体
(186, '嵌入式系统', 'HARDWARE', '嵌入式软硬件联合开发与底层驱动', 1.25),
(187, 'STM32', 'HARDWARE', 'STM32 单片机外设驱动与固件开发', 1.20),
(188, 'RTOS', 'HARDWARE', 'FreeRTOS/RT-Thread 实时操作系统开发', 1.20),
(189, 'PCB设计', 'HARDWARE', '原理图绘制、高速多层 PCB Layout', 1.25),
(190, 'Altium Designer', 'HARDWARE', '主流电子电路与 PCB 设计 EDA 工具', 1.15),
(191, '模拟/数字电路', 'HARDWARE', '硬件电路分析、电源设计与信号完整性', 1.20),
(192, 'Verilog', 'HARDWARE', '数字 IC 与 FPGA 硬件描述语言', 1.20),
(193, 'FPGA', 'HARDWARE', '可编程逻辑器件设计与时序约束', 1.20),
(194, '物联网IoT', 'HARDWARE', 'MQTT/BLE/Wi-Fi 物联网端云通信协议', 1.15),
(195, 'CAN总线', 'HARDWARE', '车载与工控总线通信协议调试', 1.10),
-- MANUFACTURING 生产制造与机械电气
(196, 'AutoCAD', 'MANUFACTURING', '二维工程制图与机械/建筑 CAD 设计', 1.25),
(197, 'SolidWorks', 'MANUFACTURING', '三维机械结构建模与装配仿真', 1.25),
(198, 'UG/NX', 'MANUFACTURING', '复杂曲面建模、模具与数控加工编程', 1.15),
(199, 'PLC编程', 'MANUFACTURING', '西门子/三菱 PLC 梯形图与工业自动化控制', 1.25),
(200, '机械设计', 'MANUFACTURING', '机构设计、公差配合、材料选型与打样', 1.25),
(201, 'ANSYS', 'MANUFACTURING', '有限元结构/热力学仿真分析', 1.15),
(202, '精益生产', 'MANUFACTURING', 'IE 产线平衡、5S 现场改善与降本增效', 1.15),
(203, '质量管理QA/QC', 'MANUFACTURING', 'IQC/IPQC/OQC 检验、8D 报告与 SPC', 1.20),
(204, 'ISO9001', 'MANUFACTURING', '质量管理体系与 IATF16949 审核标准', 1.15),
(205, '新能源汽车三电', 'MANUFACTURING', '电池BMS、电驱与电控系统研发测试', 1.20),
-- SUPPLY_CHAIN 供应链采购与物流
(206, '采购管理', 'SUPPLY_CHAIN', '寻源比价、招采执行与供应商绩效评估', 1.25),
(207, '供应链管理SCM', 'SUPPLY_CHAIN', '端到端产销协同、库存周转与交付保障', 1.25),
(208, '仓储物流WMS', 'SUPPLY_CHAIN', 'WMS 仓储作业优化、干线运输与履约时效', 1.20),
(209, '外贸跟单', 'SUPPLY_CHAIN', '国际贸易术语、订单跟进、船务与单证', 1.20),
(210, '报关报检', 'SUPPLY_CHAIN', '进出口清关单证与关务合规管理', 1.10),
(211, 'PMC生产计划', 'SUPPLY_CHAIN', '主生产计划排产与物料需求 MRP 控制', 1.15),
-- MEDICAL 医疗护理与生物制药
(212, '临床研究CRA/CRC', 'MEDICAL', '临床试验监查、中心启动与受试者管理', 1.25),
(213, 'GCP规范', 'MEDICAL', '药物临床试验质量管理规范', 1.20),
(214, 'GMP规范', 'MEDICAL', '药品生产质量管理规范与验证', 1.20),
(215, '生物医药研发', 'MEDICAL', '分子克隆、细胞培养、抗体筛选与实验设计', 1.25),
(216, 'HPLC', 'MEDICAL', '高效液相色谱分析与药物质量检测', 1.15),
(217, '医疗器械注册', 'MEDICAL', 'NMPA/FDA 器械注册法规与技术文档申报', 1.20),
(218, '临床护理', 'MEDICAL', '临床护理操作、病历规范与患者健康宣教', 1.15),
(219, '执业药师', 'MEDICAL', '药学专业知识、处方审核与合理用药指导', 1.15),
(220, '医药学术推广', 'MEDICAL', '科室会组织、文献解读与医院客户维护', 1.15),
-- EDUCATION 教育培训与科研
(221, '教师资格证', 'EDUCATION', '国家中小学/高校教师资格认证', 1.20),
(222, '学科教学', 'EDUCATION', '备课授课、分层辅导与学情诊断', 1.20),
(223, '课程研发', 'EDUCATION', '教学大纲设计、课件讲义与题库编写', 1.20),
(224, '教务运营', 'EDUCATION', '排课管理、家校沟通与续班率提升', 1.15),
(225, 'SPSS', 'EDUCATION', '统计分析软件与科研实验数据处理', 1.15),
(226, '学术写作', 'EDUCATION', '文献综述、科研基金申报与论文排版', 1.15),
-- LAW_CONSULT 法务咨询与合规
(227, '法律职业资格', 'LAW_CONSULT', '国家统一法律职业资格证书（法考）', 1.30),
(228, '合同审查', 'LAW_CONSULT', '商业合同起草、风险修订与履约审查', 1.25),
(229, '企业合规', 'LAW_CONSULT', '数据安全合规、反垄断与公司治理制度', 1.20),
(230, '知识产权', 'LAW_CONSULT', '专利商标布局、侵权维权与软著保护', 1.15),
(231, '尽职调查', 'LAW_CONSULT', '投融资法律/商业尽调与风险评估报告', 1.20),
(232, '管理咨询', 'LAW_CONSULT', 'MECE结构化拆解、战略规划与组织变革', 1.25),
(233, '商业分析', 'LAW_CONSULT', '商业模式诊断、财务测算与高层汇报', 1.20),
-- MEDIA_ARCH 视觉后期、建筑与通用办公
(234, 'Premiere Pro', 'DESIGN', '专业非线性视频剪辑软件', 1.20),
(235, 'After Effects', 'DESIGN', '影视特效与 MG 动效合成软件', 1.15),
(236, 'Illustrator', 'DESIGN', '矢量品牌与平面设计软件', 1.15),
(237, 'C4D/Blender', 'DESIGN', '三维视觉建模与渲染工具', 1.15),
(238, '短视频剪辑', 'MEDIA_ARCH', '脚本分镜、节奏剪辑与爆款信息流成片', 1.20),
(239, 'Revit BIM', 'MEDIA_ARCH', '建筑信息模型三维协同设计与碰撞检测', 1.20),
(240, '广联达造价', 'MEDIA_ARCH', '工程量清单计价、钢筋算量与预结算', 1.20),
(241, '项目管理PMP', 'PRODUCT', 'PMP/敏捷项目管理、排期风控与跨部门推动', 1.20),
(242, 'Office办公', 'GENERAL', 'Excel函数透视表、PPT商务汇报与Word排版', 1.15),
(243, '英语六级', 'GENERAL', 'CET-6 / 雅思托福及商务英语读写沟通', 1.10);

-- 补齐新技能同义词别名（确保简历和 JD 自动归一化命中）
INSERT IGNORE INTO `skill_alias` (`skill_id`, `alias_name`) VALUES
(120, '会计'), (120, '全盘账务'), (120, '财务会计'), (120, 'accounting'),
(121, '总账'), (121, '总账会计'), (121, 'general ledger'),
(122, 'fp&a'), (122, '财务bp'), (122, '经营分析'), (122, 'financial analysis'),
(124, '税务'), (124, '报税'), (124, '税务筹划'), (124, 'tax'),
(125, '审计'), (125, '内审'), (125, '外审'), (125, 'audit'),
(126, '注册会计师'), (126, '注会'), (126, 'cpa'),
(127, '初级会计'), (127, '初级会计证'),
(128, '中级会计'), (128, '中级会计证'),
(129, '用友u8'), (129, '用友nc'), (129, 'yonyou'),
(130, '金蝶云'), (130, '金蝶k3'), (130, 'kingdee'),
(131, 'sap'), (131, 'sap fico'),
(134, '合并报表'), (134, '财务三表'),
(135, '行研'), (135, '投研'), (135, '行业分析'),
(136, 'dcf'), (136, '估值建模'), (136, 'financial modeling'),
(137, '量化'), (137, 'quant'), (137, '多因子'),
(138, '风控'), (138, '风险管理'), (138, '反欺诈'), (138, 'risk management'),
(142, 'cfa'), (143, 'frm'), (144, '万得'), (144, 'wind终端'),
(146, 'recruiting'), (146, '面试评估'), (146, '人才招聘'), (146, '人才寻访'),
(147, 'hrbp'), (147, '人力资源'), (147, 'human resources'),
(148, '薪酬体系'), (148, '绩效考核'), (148, 'c&b'),
(149, 'er'), (149, '员工关系管理'),
(150, '劳动合同法'), (150, '用工合规'),
(151, 'td'), (151, '企业培训'),
(152, 'od'), (152, '组织发展'), (152, '人才盘点'),
(154, '行政'), (154, '总助'), (154, '总裁助理'),
(156, 'okr'), (156, 'kpi'),
(157, '新媒体'), (157, '内容运营'), (157, 'social media'),
(158, '小红书'), (158, 'xhs'),
(159, '抖音'), (159, '短视频运营'),
(160, '微信公众号'), (160, '公众号'),
(161, '私域运营'), (161, '企微运营'), (161, '社群'),
(162, '增长黑客'), (162, 'growth'), (162, '用户运营'),
(163, '淘宝运营'), (163, '天猫运营'), (163, '拼多多运营'), (163, 'ecommerce'),
(164, '跨境'), (164, '独立站'), (164, 'shopify'),
(165, 'amazon'), (165, '亚马逊'), (165, 'fba'),
(166, 'tiktok'), (166, '海外抖音'),
(167, '直播'), (167, '直播场控'),
(169, 'ka销售'), (169, 'to b销售'), (169, 'b2b销售'), (169, 'sales'),
(170, 'bd'), (170, '商务拓展'), (170, 'business development'),
(172, 'csm'), (172, '客户成功'), (172, 'customer success'),
(173, '售前'), (173, '解决方案工程师'), (173, 'presales'),
(175, 'crm'), (175, 'salesforce'), (175, '纷享销客'),
(178, '品牌营销'), (178, 'brand'), (178, 'marketing'),
(179, '公关'), (179, 'pr'),
(180, '巨量千川'), (180, '信息流'), (180, '广告投放'), (180, '千川'),
(181, 'seo'), (181, 'sem'),
(183, '文案'), (183, 'copywriting'),
(185, 'kol'), (185, 'koc'), (185, '达人投放'),
(186, '嵌入式'), (186, 'embedded'), (186, '单片机'), (186, 'mcu'),
(187, 'stm32'), (188, 'freertos'), (188, 'rt-thread'), (188, 'rtos'),
(189, 'pcb'), (189, '硬件设计'), (189, 'layout'),
(190, 'ad'), (190, 'altium'), (190, 'cadence'),
(192, 'verilog'), (192, 'systemverilog'), (193, 'fpga'),
(194, 'iot'), (194, '物联网'), (194, 'mqtt'),
(195, 'can bus'), (195, 'canopen'), (195, 'can总线'),
(196, 'cad'), (196, 'autocad'),
(197, 'solidworks'), (197, 'sw'),
(198, 'ug'), (198, 'nx'), (198, 'catia'),
(199, 'plc'), (199, '西门子plc'), (199, '自动化控制'),
(200, '结构设计'), (200, '机械工程师'),
(201, 'ansys'), (201, '有限元'),
(202, 'ie'), (202, 'lean'), (202, '六西格玛'),
(203, 'qc'), (203, 'qa'), (203, '质量工程师'), (203, '8d'),
(204, 'iso9001'), (204, 'iatf16949'),
(205, 'bms'), (205, '三电系统'),
(206, '采购'), (206, 'sourcing'), (206, 'procurement'),
(207, 'scm'), (207, '供应链'), (207, 'supply chain'),
(208, 'wms'), (208, '仓储物流'), (208, 'logistics'),
(209, '外贸'), (209, '单证'), (209, '跟单'),
(211, 'pmc'), (211, 'mrp'), (211, '生产计划'),
(212, 'cra'), (212, 'crc'), (212, '临床监查'),
(213, 'gcp'), (214, 'gmp'),
(215, 'pcr'), (215, 'elisa'), (215, '分子生物'),
(216, 'hplc'), (216, '液相色谱'),
(217, 'nmpa'), (217, '器械注册'),
(218, '护士'), (218, '护理'),
(219, '药师'), (219, '药学'),
(220, '医药代表'),
(221, '教资'), (221, '教师资格'),
(222, '教师'), (222, '讲师'), (222, '教学'),
(223, '教研'), (223, '课程设计'),
(225, 'spss'), (226, 'latex'),
(227, '法考'), (227, '司法考试'), (227, '律师资格'),
(228, '法务'), (228, '合同审核'), (228, 'legal'),
(229, '合规'), (229, 'compliance'),
(230, '专利'), (230, '商标'), (230, 'ip'),
(231, '尽调'),
(232, '咨询'), (232, '战略咨询'), (232, 'consulting'),
(234, 'pr'), (234, 'premiere'),
(235, 'ae'), (235, 'after effects'),
(236, 'ai设计'), (236, 'illustrator'),
(237, 'c4d'), (237, 'blender'),
(238, '剪映'), (238, '视频剪辑'),
(239, 'bim'), (239, 'revit'),
(240, '广联达'), (240, '工程造价'),
(241, 'pmp'), (241, '项目管理'), (241, 'pmo'),
(242, 'excel'), (242, 'ppt'), (242, 'office'), (242, 'word'),
(243, 'cet-6'), (243, 'cet6'), (243, '雅思'), (243, 'ielts'), (243, '英文沟通');

-- 7. 扩充全行业示范企业 (ID 7..20)
INSERT IGNORE INTO `company` (`id`, `name`, `short_name`, `industry`, `company_type`, `company_size`, `city`, `address`, `description`) VALUES
(7, '粤港澳大湾区致远证券股份有限公司', '致远证券', '金融/证券投资', '国企', '1000人以上', '深圳', '深圳市福田区益田路金融中心A座', '国内领先综合类券商，覆盖投资银行、行业研究、量化资产管理与智能风控业务。'),
(8, '立信宏达会计师事务所（特殊普通合伙）', '立信宏达', '专业服务/财会审计', '合伙制', '500-1000人', '广州', '广州市天河区珠江新城高德置地冬广场', '为上市公司与成长型企业提供年报审计、IPO 财务辅导、税务筹划与内部控制咨询。'),
(9, '广州潮玩出海跨境电子商务有限公司', '潮玩出海', '电子商务/跨境零售', '民营', '500-1000人', '广州', '广州市白云区跨境电商产业园B栋', '深耕 Amazon、TikTok Shop 与欧美独立站的品牌出海标杆企业。'),
(10, '深圳智造精密自动化装备股份有限公司', '智造精密', '智能制造/新能源装备', '上市公司', '1000人以上', '深圳', '深圳市宝安区智能制造示范基地', '专注于新能源汽车电池产线装备、工业机器人集成与高精度机电控制系统研发。'),
(11, '华南芯联半导体科技有限公司', '芯联半导体', '电子技术/半导体芯片', '民营', '500-1000人', '深圳', '深圳市南山区留仙洞总部基地', '聚焦车规级 MCU、AIoT 边缘芯片与嵌入式软硬件整体解决方案。'),
(12, '广州康瑞生物医药股份有限公司', '康瑞生物', '医药/生物工程', '上市公司', '1000人以上', '广州', '广州市黄埔区国际生物岛螺旋大道', '专注创新靶向药研发、临床试验与体外诊断医疗器械的高新技术药企。'),
(13, '北京博雅在线教育科技有限公司', '博雅教育', '教育/在线培训', '民营', '500-1000人', '北京', '北京市海淀区中关村软件园二期', '面向高校与职业人群的素质教育、编程实训与考研考证数字学习平台。'),
(14, '上海君衡律师事务所与企业合规中心', '君衡律所', '法律/企业咨询', '合伙制', '150-500人', '上海', '上海市静安区南京西路恒隆广场二座', '提供企业常年法务、投融资并购尽调、数据安全合规及知识产权全周期服务。'),
(15, '杭州迅达智慧供应链集团有限公司', '迅达供应链', '物流/供应链管理', '民营', '1000人以上', '杭州', '杭州市萧山区空港智慧物流园', '覆盖华东与跨境干线的仓配一体化、数字化采购及智慧供应链平台。'),
(16, '成都星芒品牌营销与内容传媒有限公司', '星芒传媒', '广告/文化传媒', '民营', '150-500人', '成都', '成都市高新区天府软件园G区', '专注新消费品牌整合营销、小红书/抖音内容矩阵孵化与短视频创意制作。'),
(17, '华建绿筑工程设计与建筑科技有限公司', '华建绿筑', '建筑/工程设计', '国企', '500-1000人', '武汉', '武汉市武昌区中南设计大厦', '甲级建筑工程设计院，主攻绿色智慧建筑、BIM 全生命周期设计与工程造价咨询。'),
(18, '南京慧企云人才与组织咨询有限公司', '慧企云咨询', '企业服务/管理咨询', '民营', '150-500人', '南京', '南京市建邺区河西金融城', '为大型制造与科技集团提供组织变革、薪酬绩效咨询与 SaaS 数字化交付。'),
(19, '苏州汇智新能源汽车动力科技有限公司', '汇智动力', '汽车/新能源汽车', '合资', '1000人以上', '苏州', '苏州工业园区独墅湖科教创新区', '致力于新能源汽车电驱系统、BMS 电池管理与智能座舱核心部件研发制造。'),
(20, '全球远程开放岗位聚合池（公开源）', '全球开放招聘源', '全行业/远程协作', '开放平台', '不限', '远程', '支持全国远程或分布式办公', '系统通过官方公开招聘 API（V2EX / Remotive / Jobicy）合规实时同步的外部企业岗位。');

-- 8. 扩充全行业岗位 40 个 (ID 25..64)，实现 15 大行业全覆盖
INSERT IGNORE INTO `job` (`id`, `company_id`, `hr_user_id`, `title`, `job_type`, `category_group`, `category`, `city`, `district`, `address`, `salary_min`, `salary_max`, `salary_months`, `degree_level`, `degree_name`, `exp_min_years`, `exp_max_years`, `exp_label`, `welfare_tags_json`, `description`, `requirements`, `semantic_tags_json`, `status`, `source_platform`) VALUES
-- 财务审计与税务
(25, 8, 2, '财务会计专员（总账与税务方向·校招）', 'CAMPUS', '财务审计与税务', '会计与总账', '广州', '天河区', '珠江新城高德置地冬广场', 8, 12, 13, 2, '本科', 0, 1, '应届生/校招', '["13薪","CPA考证补贴","周末双休","导师带教"]',
 '1. 负责企业日常凭证审核、费用报销入账、往来账核对及月度结账；\n2. 协助完成增值税、企业所得税等全税种纳税申报及税务档案整理；\n3. 参与月度财务报表编制与基础财务数据分析。',
 '1. 会计学、财务管理、审计学等相关专业本科及以上学历；\n2. 持有初级会计师证书，通过 CPA 部分科目者优先；\n3. 熟悉会计核算流程，熟练使用用友/金蝶财务软件及 Excel 数据透视表。',
 '["会计核算","纳税申报","初级会计师","财务报表"]', 'PUBLISHED', 'LOCAL'),

(26, 8, 2, '审计助理（年报审计/IPO项目）', 'CAMPUS', '财务审计与税务', '审计专员/经理', '广州', '天河区', '珠江新城高德置地冬广场', 9, 14, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","项目奖金","出差补贴","晋升透明"]',
 '1. 协助项目经理执行上市公司年报审计、内控审计及 IPO 专项审计程序；\n2. 独立完成货币资金、往来款、收入成本等科目的审计底稿编制与函证核查；\n3. 与客户财务团队沟通核实账务差异。',
 '1. 审计、会计、财务管理本科及以上学历；\n2. 熟悉企业会计准则与审计实务，熟练操作 Excel 与财务分析工具；\n3. 已通过 CPA 会计/审计科目或具备事务所实习经历优先。',
 '["审计实务","CPA","财务报表","尽职调查"]', 'PUBLISHED', 'LOCAL'),

(27, 4, 4, '财务分析与业务财务 BP（校招）', 'CAMPUS', '财务审计与税务', '财务分析与BP', '杭州', '余杭区', '未来科技城EFC', 11, 16, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","餐补","周末双休","大厂平台"]',
 '1. 深入电商业务线，负责月度经营损益分析、预算编制与执行差异追踪；\n2. 搭建商品毛利、投放 ROI 与费用效益模型，为业务决策提供数据支撑；\n3. 推动业财系统（SAP/ERP）流程优化。',
 '1. 财务、会计、金融、统计学本科及以上学历；\n2. 熟练使用 Excel、SQL 或 Power BI 进行财务分析与预算管理；\n3. 了解 SAP FICO、ERP 或持有中级会计师/CPA 部分科目加分。',
 '["财务分析","预算管理","SAP FICO","业务财务BP"]', 'PUBLISHED', 'LOCAL'),

-- 金融投资与风控
(28, 7, 3, '行业研究助理（科技与新能源方向）', 'CAMPUS', '金融投资与风控', '行业研究与分析', '深圳', '福田区', '益田路金融中心A座', 15, 24, 16, 3, '硕士', 0, 2, '应届硕士/1-2年', '["16薪","国企券商","年终奖丰厚","补充医疗"]',
 '1. 跟踪人工智能、半导体与新能源汽车产业链动态，收集整理宏观与行业数据；\n2. 使用 Wind 终端搭建上市公司财务建模与 DCF 估值模型；\n3. 协助首席分析师撰写深度行业研究报告与路演材料。',
 '1. 金融、经济、理工科复合背景硕士及以上学历；\n2. 具备扎实的行业研究与财务建模能力，熟练使用 Wind、Excel 与 Python；\n3. 通过 CFA / CPA / 证券从业资格者优先。',
 '["行业研究","财务建模","Wind","CFA","券商行研"]', 'PUBLISHED', 'LOCAL'),

(29, 7, 3, '金融风控与反欺诈策略分析师', 'CAMPUS', '金融投资与风控', '风控与合规审核', '深圳', '福田区', '益田路金融中心A座', 14, 21, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","六险二金","周末双休","体检"]',
 '1. 负责消费金融与信贷业务的风险监控指标体系建设与策略调优；\n2. 基于 SQL 与 Python 挖掘欺诈特征，协助构建信用评分卡与风控规则引擎；\n3. 输出风控效果复盘与合规评估报告。',
 '1. 数学、统计、金融工程、计算机本科及以上学历；\n2. 熟练使用 SQL、Python(Pandas/Scikit-learn)，了解风险控制与信贷审批逻辑；\n3. 持有 FRM / CFA 或具备金融风控实习经验加分。',
 '["风险控制","SQL","Python","FRM","信贷风控"]', 'PUBLISHED', 'LOCAL'),

(30, 5, 4, '量化策略研究工程师', 'FULLTIME', '金融投资与风控', '量化与金融工程', '上海', '浦东新区', '张江高科软件园', 25, 40, 16, 3, '硕士', 1, 4, '1-4年', '["16薪","业绩提成","顶配算力","带薪年假"]',
 '1. 负责股票与期货市场多因子量化交易策略研发、因子挖掘及回测验证；\n2. 优化高频数据处理管道与机器学习预测模型，控制组合回撤与风险敞口。',
 '1. 金融工程、数学、物理、计算机硕士及以上学历，1年以上量化研究经验；\n2. 精通 Python、C++、Machine Learning 与统计建模，熟悉 Wind 与高频行情数据。',
 '["量化交易","Python","Machine Learning","金融工程"]', 'PUBLISHED', 'LOCAL'),

-- 运营与电商新媒体
(31, 16, 2, '新媒体运营专员（小红书/抖音内容增长）', 'CAMPUS', '运营与电商新媒体', '新媒体运营', '广州', '海珠区', '琶洲互联网创新区', 8, 13, 13, 2, '本科', 0, 1, '应届生/校招', '["13薪","弹性打卡","爆款奖金","扁平年轻"]',
 '1. 负责品牌小红书、抖音与微信公众号矩阵的日常选题、文案撰写、排期发布与互动维护；\n2. 拆解行业爆文规律，配合拍摄与剪辑团队产出高转化种草内容；\n3. 跟踪阅读量、互动率、私域引流等数据，持续迭代内容策略。',
 '1. 新闻传播、市场营销、汉语言或相关专业本科及以上学历；\n2. 熟悉小红书运营、抖音运营与公众号运营玩法，具备扎实文案策划与短视频剪辑基础；\n3. 有个人自媒体账号孵化或爆款笔记作品集者优先。',
 '["新媒体运营","小红书运营","抖音运营","文案策划"]', 'PUBLISHED', 'LOCAL'),

(32, 9, 2, '跨境电商运营专员（Amazon / TikTok Shop）', 'CAMPUS', '运营与电商新媒体', '跨境电商运营', '广州', '白云区', '跨境电商产业园B栋', 9, 15, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","提成丰厚","跨境大卖","下午茶"]',
 '1. 负责 Amazon 欧美站点店铺日常运营，包括选品调研、Listing 文案与 SEO 优化、FBA 补货及评价维护；\n2. 制定并优化站内 PPC 广告与 TikTok 海外达人种草推广计划，提升转化与 ROI；\n3. 分析销售、库存周转及竞品数据，输出周度经营复盘。',
 '1. 国际贸易、商务英语、电子商务等相关专业本科及以上，英语六级(CET-6)读写流利；\n2. 熟悉跨境电商与亚马逊运营基础流程，熟练使用 Excel 数据分析；\n3. 了解 TikTok运营、独立站或具备跨境实习经历优先。',
 '["跨境电商","亚马逊运营","TikTok运营","英语六级"]', 'PUBLISHED', 'LOCAL'),

(33, 4, 4, '电商运营与用户增长专员', 'CAMPUS', '运营与电商新媒体', '电商运营', '杭州', '余杭区', '未来科技城EFC', 10, 15, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","大促奖金","周末双休","免费健身房"]',
 '1. 负责天猫/京东旗舰店活动策划、商品上新、页面转化率优化与大促资源对接；\n2. 结合企微社群运营与会员体系提升老客复购，通过漏斗数据分析优化用户增长路径。',
 '1. 本科及以上学历，熟悉电商运营、活动运营与用户增长方法论；\n2. 具备良好数据分析能力（Excel/SQL），熟悉直通车/巨量千川投放逻辑加分。',
 '["电商运营","活动运营","用户增长","社群运营"]', 'PUBLISHED', 'LOCAL'),

-- 市场公关与广告
(34, 16, 2, '品牌市场与整合营销策划（校招）', 'CAMPUS', '市场公关与广告', '品牌与公关(PR)', '成都', '高新区', '天府软件园G区', 9, 14, 13, 2, '本科', 0, 1, '应届生/校招', '["13薪","周末双休","创意氛围","年度旅游"]',
 '1. 参与品牌年度传播战役策划、整合营销方案撰写与线上线下活动执行；\n2. 维护垂直媒体与 KOL/KOC 达人资源库，统筹内容种草与新闻公关稿发布；\n3. 监测品牌舆情与活动 ROI，沉淀市场调研洞察报告。',
 '1. 市场营销、广告学、传播学本科及以上学历；\n2. 具备优秀文案策划、品牌推广与活动策划能力，熟悉 KOL投放与公关PR流程；\n3. 熟练制作高品质 PPT 策划方案。',
 '["品牌推广","公关PR","活动策划","KOL投放"]', 'PUBLISHED', 'LOCAL'),

(35, 9, 2, '效果广告信息流投放优化师', 'CAMPUS', '市场公关与广告', '市场推广与投放', '广州', '白云区', '跨境电商产业园B栋', 10, 16, 13, 2, '本科', 0, 2, '应届/1-2年', '["高额提成","周末双休","餐补","扁平团队"]',
 '1. 负责巨量千川、腾讯广告、小红书聚光等信息流账户搭建、出价策略与预算分配；\n2. 与设计/剪辑团队共创高点击率广告素材，开展 A/B 测试持续降低获客成本；\n3. 监控消耗、CTR、CVR、ROI 等核心指标并按日复盘。',
 '1. 本科及以上学历，对数字敏感、逻辑清晰；\n2. 熟悉信息流投放与 SEO/SEM 基本逻辑，精通 Excel 数据分析；\n3. 有千川/小红书投放或数据分析实习经验优先。',
 '["信息流投放","SEO/SEM","数据分析","广告优化"]', 'PUBLISHED', 'LOCAL'),

-- 人力资源与行政
(36, 18, 4, '人力资源专员 / HRBP 管培生（校招）', 'CAMPUS', '人力资源与行政', 'HRBP', '南京', '建邺区', '河西金融城', 8, 12, 13, 2, '本科', 0, 1, '应届生/校招', '["13薪","双休","管理培训生","导师轮岗"]',
 '1. 深入研发与业务部门，协助开展校招/社招简历筛选、面试邀约与候选人跟进；\n2. 参与员工入转调离、员工关系关怀、绩效考核落地及团队文化活动组织；\n3. 收集业务人才需求，协助推进人才盘点与培训开发项目。',
 '1. 人力资源管理、心理学、行政管理等相关专业本科及以上学历；\n2. 熟悉招聘面试、HRBP 与劳动法基础知识，亲和力强、沟通表达优秀；\n3. 熟练使用 Office 办公软件，有大厂或猎头实习经验优先。',
 '["HRBP","招聘面试","员工关系","劳动法"]', 'PUBLISHED', 'LOCAL'),

(37, 1, 2, '薪酬绩效与人事专员', 'FULLTIME', '人力资源与行政', '薪酬绩效', '广州', '天河区', '科韵路软件园A座', 10, 15, 14, 2, '本科', 1, 3, '1-3年', '["14薪","五险一金","弹性打卡","体检"]',
 '1. 负责公司月度薪资核算、个税申报、五险一金增减员及人工成本统计分析；\n2. 协助推动季度 OKR/KPI 绩效评估流程落地与结果校准；\n3. 解答员工薪酬福利咨询，防范用工合规风险。',
 '1. 本科及以上学历，1年以上薪酬绩效或人事运营经验；\n2. 精通 Excel 函数与数据透视表，熟悉社保公积金政策与劳动法；\n3. 做事严谨细致、保密意识强。',
 '["薪酬绩效","社保公积金","OKR/KPI","Excel"]', 'PUBLISHED', 'LOCAL'),

(38, 18, 4, '行政专员与总裁助理', 'CAMPUS', '人力资源与行政', '行政与总裁助理', '上海', '静安区', '南京西路商圈', 9, 13, 13, 2, '本科', 0, 2, '应届/1-2年', '["13薪","高管带教","周末双休","带薪年假"]',
 '1. 协助高管安排商务日程、会议纪要整理、跨部门重点事项督办及重要公文写作；\n2. 统筹公司办公环境维护、供应商采购比价、大型年会与团建活动执行。',
 '1. 本科及以上学历，具备优秀的公文写作、沟通协调与多任务推进能力；\n2. 熟练使用 Office(PPT/Word/Excel)，形象气质佳、抗压能力强。',
 '["行政管理","公文写作","Office办公","会务统筹"]', 'PUBLISHED', 'LOCAL'),

-- 销售商务与客服
(39, 1, 2, '企业级 SaaS 大客户销售（KA/校招）', 'CAMPUS', '销售商务与客服', '大客户销售(KA)', '广州', '天河区', '科韵路软件园A座', 10, 18, 14, 2, '本科', 0, 2, '应届/1-2年', '["无责底薪+高提成","销冠带教","五险一金","双休"]',
 '1. 面向高校与中大型企业推广公司智能招聘与云平台 SaaS 产品，完成年度业绩目标；\n2. 负责线索开拓、客户拜访、需求挖掘、商务谈判、招投标协同及回款跟进；\n3. 使用 CRM 系统规范管理商机漏斗与客户关系。',
 '1. 本科及以上学历，专业不限，目标感强、热爱沟通与挑战高薪；\n2. 具备良好商务谈判与方案表达能力，熟悉 CRM 或 B2B 销售流程优先。',
 '["大客户销售","商务谈判","CRM","招投标"]', 'PUBLISHED', 'LOCAL'),

(40, 18, 4, '客户成功经理（CSM / SaaS交付）', 'CAMPUS', '销售商务与客服', '客户成功(CSM)', '上海', '浦东新区', '张江高科软件园', 11, 16, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","续费奖金","周末双休","培训完善"]',
 '1. 负责企业签约客户的产品上线培训、业务流程配置与活跃度提升；\n2. 定期开展客户健康度回访，联合产品与研发解决使用痛点，保障高续费率与增购；\n3. 沉淀行业最佳实践案例与客户成功手册。',
 '1. 本科及以上学历，具备优秀同理心、逻辑分析与项目推进能力；\n2. 熟悉 SaaS 客户成功CSM、售前技术支持或项目管理流程者优先。',
 '["客户成功CSM","CRM","售前技术支持","项目管理PMP"]', 'PUBLISHED', 'LOCAL'),

(41, 2, 3, 'AI 解决方案售前工程师', 'FULLTIME', '销售商务与客服', '售前技术支持', '深圳', '南山区', '科技生态园9栋B座', 18, 28, 15, 2, '本科', 1, 4, '1-4年', '["15薪","项目提成","六险一金","双休"]',
 '1. 配合大客户销售开展政企客户技术交流、AI 产品 Demo 演示与需求调研；\n2. 独立编写高质量行业解决方案 PPT、技术标书及 POC 验证方案；\n3. 提炼客户共性需求反馈产品团队迭代。',
 '1. 计算机、信息管理等相关专业本科及以上，1年以上 ToB 售前或研发经验；\n2. 熟悉云计算、Spring Boot/LLM/RAG 架构，具备出色演讲与招投标方案撰写能力。',
 '["售前技术支持","招投标","LLM","商务谈判"]', 'PUBLISHED', 'LOCAL'),

-- 电子硬件与半导体
(42, 11, 3, '硬件电路工程师（PCB/模拟数字电路）', 'CAMPUS', '电子硬件与半导体', '硬件工程师', '深圳', '南山区', '留仙洞总部基地', 13, 20, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","实验室顶配","六险一金","专利奖"]',
 '1. 负责 AIoT 智能硬件产品的核心板原理图设计、器件选型、高速多层 PCB Layout；\n2. 完成样机焊接调试、示波器波形测试、EMC/EMI 整改及量产导入；\n3. 编写硬件规格书与测试验证文档。',
 '1. 电子信息工程、自动化、通信工程本科及以上学历；\n2. 扎实掌握模拟/数字电路基础，熟练使用 Altium Designer 或 Cadence 进行 PCB设计；\n3. 参加过全国大学生电子设计竞赛或熟悉 STM32/CAN总线者优先。',
 '["PCB设计","Altium Designer","模拟/数字电路","STM32"]', 'PUBLISHED', 'LOCAL'),

(43, 11, 3, '数字 IC / FPGA 开发工程师', 'CAMPUS', '电子硬件与半导体', '芯片/IC设计', '深圳', '南山区', '留仙洞总部基地', 18, 28, 15, 3, '硕士', 0, 2, '应届硕士/1-2年', '["15薪","股票期权","餐补","人才房补贴"]',
 '1. 负责边缘 AI 芯片子模块 RTL 设计、功能仿真、综合与时序收敛；\n2. 在 FPGA 原型平台上完成模块验证与联调，输出设计文档。',
 '1. 微电子、集成电路、电子科学与技术硕士及以上学历；\n2. 精通 Verilog/SystemVerilog 与 FPGA 开发流程，熟悉 Linux 与脚本工具。',
 '["Verilog","FPGA","数字电路","Linux"]', 'PUBLISHED', 'LOCAL'),

(44, 19, 4, '嵌入式软件工程师（STM32 / RTOS / 车规）', 'CAMPUS', '电子硬件与半导体', '嵌入式开发', '苏州', '工业园区', '独墅湖科教创新区', 14, 21, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","合资福利","免费班车","双休"]',
 '1. 负责新能源汽车控制器（BMS/VCU）的嵌入式 C/C++ 底层驱动与应用软件开发；\n2. 基于 FreeRTOS 实现多任务调度、CAN总线通信协议栈及诊断模块开发；\n3. 配合硬件工程师完成台架联调与实车测试。',
 '1. 电子、自动化、计算机、车辆工程本科及以上学历；\n2. 精通 C/C++，熟练使用 STM32、RTOS、CAN总线及常见外设通信协议；\n3. 了解新能源汽车三电系统或 AUTOSAR 架构优先。',
 '["嵌入式系统","STM32","RTOS","CAN总线","C"]', 'PUBLISHED', 'LOCAL'),

-- 生产制造与机械电气
(45, 10, 3, '机械结构设计工程师（智能装备·校招）', 'CAMPUS', '生产制造与机械电气', '机械结构工程师', '深圳', '宝安区', '智能制造示范基地', 11, 17, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","上市制造","包住/房补","专利激励"]',
 '1. 负责新能源自动化产线设备非标机械结构设计、标准件选型及气动/传动机构计算；\n2. 使用 SolidWorks 与 AutoCAD 输出三维装配模型、二维工程图及 BOM 清单；\n3. 跟进加工打样、现场装配调试与结构持续优化。',
 '1. 机械设计制造及其自动化、机电一体化本科及以上学历；\n2. 熟练使用 SolidWorks、AutoCAD，了解公差配合、机加工工艺及常用金属材料；\n3. 熟悉 ANSYS 有限元分析或 UG/NX 者优先。',
 '["机械设计","SolidWorks","AutoCAD","ANSYS"]', 'PUBLISHED', 'LOCAL'),

(46, 10, 3, '电气与 PLC 自动化工程师', 'CAMPUS', '生产制造与机械电气', '电气与PLC自动化', '深圳', '宝安区', '智能制造示范基地', 12, 18, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","出差补贴","五险一金","技能津贴"]',
 '1. 负责非标自动化设备电气原理图绘制、电控柜元件选型及接线指导；\n2. 编写西门子/三菱 PLC 控制程序、伺服运动控制及 HMI 触摸屏人机界面；\n3. 参与客户现场联机调试与故障排查。',
 '1. 电气工程及其自动化、自动化相关专业本科及以上学历；\n2. 熟练掌握 PLC编程（西门子 S7-1200/1500）、AutoCAD 电气绘图与常用传感器调试。',
 '["PLC编程","AutoCAD","工业自动化","电气控制"]', 'PUBLISHED', 'LOCAL'),

(47, 19, 4, '质量工程师（QA/QC · 新能源汽车）', 'CAMPUS', '生产制造与机械电气', '质量管理(QA/QC)', '苏州', '工业园区', '独墅湖科教创新区', 10, 15, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","六险一金","餐补","双休"]',
 '1. 负责动力电池与电驱产线制程质量监控（IPQC/OQC）、异常围堵及 8D 改善报告推动；\n2. 维护 ISO9001 / IATF16949 质量体系文件，开展 SPC 统计过程控制与良率提升。',
 '1. 工业工程、材料、机械、质量管理相关专业本科及以上学历；\n2. 熟悉质量管理QA/QC方法、ISO9001、精益生产工具与 Excel 数据统计。',
 '["质量管理QA/QC","ISO9001","精益生产","新能源汽车三电"]', 'PUBLISHED', 'LOCAL'),

-- 供应链采购与物流
(48, 15, 4, '供应链与采购管培生（校招）', 'CAMPUS', '供应链采购与物流', '采购专员/经理', '杭州', '萧山区', '空港智慧物流园', 9, 14, 14, 2, '本科', 0, 1, '应届生/校招', '["14薪","轮岗培养","餐补房补","双休"]',
 '1. 负责供应商寻源开发、询比议价、合同签订与供应商季度绩效评估；\n2. 协同 PMC 与仓储物流团队监控采购交付周期、安全库存及成本优化；\n3. 维护 ERP 采购订单与对账结算流程。',
 '1. 供应链管理、物流管理、工业工程、国际贸易本科及以上学历；\n2. 熟悉采购管理、供应链管理SCM 与 ERP 系统操作，具备良好成本谈判与 Excel 分析能力。',
 '["采购管理","供应链管理SCM","ERP","PMC生产计划"]', 'PUBLISHED', 'LOCAL'),

(49, 15, 4, '智慧仓储与物流运营专员', 'CAMPUS', '供应链采购与物流', '仓储与物流运营', '杭州', '萧山区', '空港智慧物流园', 8, 13, 13, 2, '本科', 0, 2, '应届/1-2年', '["13薪","五险一金","晋升快","体检"]',
 '1. 负责智慧仓 WMS 系统入库、分拣、盘点与干线发运时效监控；\n2. 基于历史订单数据优化仓内动线与波次策略，降低错漏发率与单票履约成本。',
 '1. 物流工程、供应链管理、工业工程本科及以上；\n2. 熟悉仓储物流WMS、精益生产与 Excel/SQL 数据分析。',
 '["仓储物流WMS","供应链管理SCM","数据分析","精益生产"]', 'PUBLISHED', 'LOCAL'),

(50, 9, 2, '外贸跟单与关务物流专员', 'CAMPUS', '供应链采购与物流', '外贸跟单/报关', '广州', '白云区', '跨境电商产业园B栋', 8, 12, 13, 2, '本科', 0, 2, '应届/1-2年', '["13薪","周末双休","外贸平台","下午茶"]',
 '1. 负责海外客户及 FBA 头程订单排产跟进、订舱出货、发票箱单等报关单证制作；\n2. 对接货代与报关行处理清关异常，把控跨境履约时效与物流费用核算。',
 '1. 国际经济与贸易、英语、物流管理本科及以上，英语六级读写熟练；\n2. 熟悉外贸跟单、国际贸易术语与报关报检基本流程。',
 '["外贸跟单","报关报检","英语六级","供应链管理SCM"]', 'PUBLISHED', 'LOCAL'),

-- 医疗护理与生物制药
(51, 12, 2, '临床监查员（CRA / 创新药方向）', 'CAMPUS', '医疗护理与生物制药', '临床研究(CRA/CRC)', '广州', '黄埔区', '国际生物岛螺旋大道', 10, 16, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","上市药企","出差补贴","六险一金"]',
 '1. 严格遵循 GCP 规范，负责临床试验研究中心的启动、定期监查、数据核查（SDV）及关闭访视；\n2. 协助医院研究者解决试验执行问题，把控入组进度与方案依从性；\n3. 整理临床试验文档并按时提交监查报告。',
 '1. 临床医学、药学、护理学、生物医药相关专业本科及以上学历；\n2. 熟悉临床研究CRA/CRC 流程与 GCP规范，具备良好英语文献阅读与医院沟通能力。',
 '["临床研究CRA/CRC","GCP规范","生物医药","英语六级"]', 'PUBLISHED', 'LOCAL'),

(52, 12, 2, '生物医药研发工程师（细胞与质量分析）', 'CAMPUS', '医疗护理与生物制药', '生物医药研发', '广州', '黄埔区', '国际生物岛螺旋大道', 12, 19, 14, 3, '硕士', 0, 2, '应届硕士/1-2年', '["14薪","生物岛班车","科研奖金","六险一金"]',
 '1. 参与单抗与重组蛋白药物的工艺开发、细胞培养及体外活性检测；\n2. 使用 HPLC 高效液相色谱等仪器完成样品纯度分析与质量方法学验证，按 GMP 规范记录实验数据。',
 '1. 生物学、药学、生物工程硕士及以上学历；\n2. 熟练掌握生物医药研发实验技能与 HPLC 分析，了解 GMP规范与学术写作。',
 '["生物医药研发","HPLC","GMP规范","学术写作"]', 'PUBLISHED', 'LOCAL'),

(53, 12, 2, '医疗器械注册与医药学术推广专员', 'CAMPUS', '医疗护理与生物制药', '医疗器械研发/注册', '广州', '黄埔区', '国际生物岛螺旋大道', 9, 15, 13, 2, '本科', 0, 2, '应届/1-2年', '["13薪","周末双休","绩效奖金","餐补"]',
 '1. 负责体外诊断（IVD）与二/三类医疗器械 NMPA 注册申报资料编写、检测送检及审评跟进；\n2. 协助开展医院科室学术推广会、临床文献解读及产品合规宣传。',
 '1. 生物医学工程、药学、医学检验本科及以上；\n2. 了解医疗器械注册法规、GMP规范或具备执业药师/医药学术推广经历优先。',
 '["医疗器械注册","GMP规范","医药学术推广","执业药师"]', 'PUBLISHED', 'LOCAL'),

-- 教育培训与科研
(54, 13, 3, '中学学科教师 / 教研专员（数理/英语）', 'CAMPUS', '教育培训与科研', '学科教师', '北京', '海淀区', '中关村软件园二期', 12, 18, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","寒暑假福利","五险一金","课酬激励"]',
 '1. 负责中学数理或英语核心课程的线上/线下授课、备课磨课与课后答疑辅导；\n2. 参与标准化讲义、分层题库及 AI 伴学知识点图谱的课程研发工作；\n3. 定期与家长反馈学情，持续提升教学满意度与续班率。',
 '1. 师范类或相关学科本科及以上学历，持有对应学段教师资格证；\n2. 具备出色表达感染力、学科教学与课程研发能力，熟悉 Office 与多媒体课件制作。',
 '["教师资格证","学科教学","课程研发","教务运营"]', 'PUBLISHED', 'LOCAL'),

(55, 13, 3, 'Python 与 AI 编程实训讲师', 'CAMPUS', '教育培训与科研', '职业/编程讲师', '北京', '海淀区', '中关村软件园二期', 13, 20, 14, 2, '本科', 0, 3, '应届/1-3年', '["14薪","双休","技术教研","弹性办公"]',
 '1. 负责高校与成人实训营的 Python、数据分析与大模型应用课程讲授及项目带练；\n2. 迭代实训案例代码库与评测题库，指导学员完成毕业设计及求职作品集。',
 '1. 计算机、软件工程本科及以上学历，熟悉 Python、LLM 或 Web 开发；\n2. 热爱分享与教学，具备课程研发与良好演讲表达能力。',
 '["Python","LLM","课程研发","学科教学"]', 'PUBLISHED', 'LOCAL'),

(56, 13, 3, '高校科研助理与统计分析专员', 'INTERN', '教育培训与科研', '高校科研助理', '广州', '番禺区', '大学城科研孵化基地', 6, 9, 12, 2, '本科', 0, 1, '应届/实习', '["科研背书","论文署名机会","双休","弹性打卡"]',
 '1. 协助课题组开展文献综述梳理、问卷/实验数据采集与 SPSS/Python 统计建模；\n2. 参与研究报告、学术论文排版（LaTeX/Word）与科研项目结题材料整理。',
 '1. 统计学、教育学、心理学、计算机等相关专业本科及以上；\n2. 熟练使用 SPSS 或 Python(Pandas) 数据分析，具备良好学术写作与英语六级阅读能力。',
 '["SPSS","学术写作","数据分析","英语六级"]', 'PUBLISHED', 'LOCAL'),

-- 产品与项目管理（新增非纯技术 PM/PMO）
(57, 1, 2, '项目经理 / PMO（数字化交付方向）', 'FULLTIME', '产品与项目管理', '项目经理/PMO', '广州', '天河区', '科韵路软件园A座', 15, 22, 14, 2, '本科', 2, 5, '2-5年', '["14薪","项目奖金","周末双休","五险一金"]',
 '1. 统筹政企数字化与 AI 平台项目的立项、里程碑排期、资源协调、风险管控与验收交付；\n2. 组织需求评审与敏捷迭代例会，打通产品、研发、测试与客户沟通链路。',
 '1. 本科及以上学历，2年以上软件或数字化项目管理经验；\n2. 持有项目管理PMP证书优先，具备极强跨部门推进与文档管理能力。',
 '["项目管理PMP","敏捷交付","产品设计","风险管控"]', 'PUBLISHED', 'LOCAL'),

-- 视觉与创意设计（新增视频剪辑与品牌视觉）
(58, 16, 2, '品牌视觉与短视频剪辑设计师', 'CAMPUS', '视觉与创意设计', '视频剪辑与后期', '成都', '高新区', '天府软件园G区', 8, 13, 13, 2, '本科', 0, 2, '应届/1-2年', '["13薪","作品集直通","双休","Mac工作站"]',
 '1. 负责新消费品牌抖音/小红书短视频脚本分镜落地、剪辑调色、花字特效及信息流素材成片；\n2. 协助完成电商详情页、海报主视觉与品牌包装平面延展设计。',
 '1. 视觉传达、数字媒体艺术、动画等相关专业本科及以上；\n2. 熟练使用 Premiere Pro、After Effects、Photoshop 与 Illustrator，了解 C4D/Blender 加分；\n3. 投递需附个人剪辑或视觉作品集。',
 '["Premiere Pro","After Effects","短视频剪辑","Photoshop"]', 'PUBLISHED', 'LOCAL'),

-- 法务咨询与建筑传媒
(59, 14, 4, '企业法务与数据合规专员（校招）', 'CAMPUS', '法务咨询与建筑传媒', '企业法务与合规', '上海', '静安区', '南京西路恒隆广场二座', 12, 18, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","顶尖律所平台","双休","专业培训"]',
 '1. 负责企业商业合同审查、标准协议模板起草及履约风险提示；\n2. 协助开展隐私保护、数据安全合规评估、知识产权布局及投融资法律尽职调查；\n3. 跟踪行业最新法律法规变化并输出合规指引。',
 '1. 法学专业本科及以上学历，已通过国家法律职业资格考试（法考 A 证）优先；\n2. 熟悉合同审查、企业合规、劳动法与知识产权法律实务，文字功底严谨。',
 '["法律职业资格","合同审查","企业合规","知识产权"]', 'PUBLISHED', 'LOCAL'),

(60, 18, 4, '管理咨询顾问助理（战略与组织数字化）', 'CAMPUS', '法务咨询与建筑传媒', '管理与战略咨询', '上海', '浦东新区', '陆家嘴金融城', 13, 20, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","项目奖金","高层视野","双休"]',
 '1. 参与制造业与科技企业的战略规划、商业模式诊断与组织薪酬变革咨询项目；\n2. 负责行业桌面研究、高管访谈纪要、Excel 财务测算与高质量咨询汇报 PPT 撰写。',
 '1. 经管、工商管理、工程或复合背景本科及以上（硕士优先）；\n2. 具备扎实管理咨询结构化思维、商业分析与市场调研能力，精通 PPT 与 Excel。',
 '["管理咨询","商业分析","行业研究","Office办公"]', 'PUBLISHED', 'LOCAL'),

(61, 17, 2, 'BIM 建筑设计师与工程造价助理', 'CAMPUS', '法务咨询与建筑传媒', '建筑与工程造价', '武汉', '武昌区', '中南设计大厦', 8, 13, 13, 2, '本科', 0, 2, '应届/1-2年', '["国企设计院","六险二金","周末双休","考证补贴"]',
 '1. 参与大型公建与绿色园区项目的 Revit BIM 三维建模、管线综合碰撞检测与出图；\n2. 协助使用广联达造价软件完成工程量清单算量、招标控制价与竣工结算审核。',
 '1. 土木工程、建筑学、工程造价、工程管理本科及以上学历；\n2. 熟练使用 AutoCAD、Revit BIM 与广联达造价软件，踏实细致。',
 '["Revit BIM","广联达造价","AutoCAD","工程造价"]', 'PUBLISHED', 'LOCAL'),

(62, 16, 2, '全媒体内容编导与节目策划', 'CAMPUS', '法务咨询与建筑传媒', '传媒编导与服务管理', '成都', '高新区', '天府软件园G区', 8, 12, 13, 2, '本科', 0, 1, '应届生/校招', '["13薪","年轻团队","弹性办公","爆款激励"]',
 '1. 负责品牌微纪录片、人物专访与垂类短视频栏目的选题策划、脚本分镜撰写及现场拍摄统筹；\n2. 与剪辑及新媒体运营紧密配合，把控成片节奏与全网传播数据复盘。',
 '1. 广播电视编导、新闻学、数字媒体相关专业本科及以上；\n2. 具备出色文案策划、短视频剪辑（Premiere Pro）与新媒体运营网感。',
 '["文案策划","短视频剪辑","新媒体运营","Premiere Pro"]', 'PUBLISHED', 'LOCAL'),

-- 补充两个跨城市热门校招技术/设计岗
(63, 2, 3, 'AIGC 多模态产品经理（北京/远程）', 'CAMPUS', '产品与项目管理', 'AI产品经理', '北京', '海淀区', '中关村人工智能产业园', 16, 24, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","支持混合办公","AI前沿","六险一金"]',
 '1. 负责面向全行业求职者与 HR 的智能文档分析、AI 面试辅助与对话式推荐产品规划；\n2. 编写高质量 PRD、评估大模型效果指标并推进 Prompt 与 RAG 体验迭代。',
 '1. 本科及以上学历，熟练使用 Axure、Figma 与数据分析方法；\n2. 深度理解 LLM、RAG、Prompt Engineering 能力边界，有 AI 产品实习经验优先。',
 '["产品设计","LLM","RAG","Figma","AI产品经理"]', 'PUBLISHED', 'LOCAL'),

(64, 15, 4, '企业级客户服务与运营支持主管', 'FULLTIME', '销售商务与客服', '客服专员/主管', '广州', '天河区', '智慧物流运营中心', 9, 14, 13, 1, '大专', 1, 3, '1-3年', '["13薪","五险一金","双休","绩效奖金"]',
 '1. 负责大客户物流异常工单升级处理、SLA 时效保障与客诉根因复盘；\n2. 搭建客服知识库与质检标准，协助提升客户满意度与团队服务效率。',
 '1. 大专及以上学历，1年以上客服运营、供应链交付或 CRM 工单管理经验；\n2. 情绪稳定、沟通清晰，熟练使用 Excel 汇总服务指标。',
 '["客户服务","CRM","仓储物流WMS","Office办公"]', 'PUBLISHED', 'LOCAL');

-- 9. 为新增 40 个全行业岗位建立标准化 job_skill 映射（REQUIRED 必需 / PREFERRED 加分）
INSERT IGNORE INTO `job_skill` (`job_id`, `skill_id`, `raw_name`, `normalized_name`, `requirement_type`, `weight`) VALUES
-- Job 25 财务会计
(25, 120, '会计核算', '会计核算', 'REQUIRED', 1.30),
(25, 124, '纳税申报', '纳税申报', 'REQUIRED', 1.20),
(25, 127, '初级会计师', '初级会计师', 'REQUIRED', 1.15),
(25, 134, '财务报表', '财务报表', 'REQUIRED', 1.20),
(25, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10),
(25, 129, '用友', '用友', 'PREFERRED', 0.90),
(25, 130, '金蝶', '金蝶', 'PREFERRED', 0.90),
(25, 126, 'CPA', 'CPA', 'PREFERRED', 1.00),
-- Job 26 审计助理
(26, 125, '审计实务', '审计实务', 'REQUIRED', 1.30),
(26, 120, '会计核算', '会计核算', 'REQUIRED', 1.20),
(26, 134, '财务报表', '财务报表', 'REQUIRED', 1.20),
(26, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10),
(26, 126, 'CPA', 'CPA', 'PREFERRED', 1.00),
(26, 122, '财务分析', '财务分析', 'PREFERRED', 0.90),
-- Job 27 财务分析与BP
(27, 122, '财务分析', '财务分析', 'REQUIRED', 1.30),
(27, 133, '预算管理', '预算管理', 'REQUIRED', 1.20),
(27, 55, 'SQL', 'SQL', 'REQUIRED', 1.10),
(27, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10),
(27, 131, 'SAP FICO', 'SAP FICO', 'PREFERRED', 0.95),
(27, 78, 'Power BI', 'Power BI', 'PREFERRED', 0.90),
(27, 126, 'CPA', 'CPA', 'PREFERRED', 0.95),
-- Job 28 行业研究
(28, 135, '行业研究', '行业研究', 'REQUIRED', 1.30),
(28, 136, '财务建模', '财务建模', 'REQUIRED', 1.30),
(28, 144, 'Wind', 'Wind', 'REQUIRED', 1.15),
(28, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.05),
(28, 142, 'CFA', 'CFA', 'PREFERRED', 1.00),
(28, 8, 'Python', 'Python', 'PREFERRED', 0.90),
-- Job 29 金融风控
(29, 138, '风险控制', '风险控制', 'REQUIRED', 1.30),
(29, 55, 'SQL', 'SQL', 'REQUIRED', 1.25),
(29, 8, 'Python', 'Python', 'REQUIRED', 1.20),
(29, 69, 'Pandas', 'Pandas', 'REQUIRED', 1.10),
(29, 143, 'FRM', 'FRM', 'PREFERRED', 0.95),
(29, 68, 'Scikit-learn', 'Scikit-learn', 'PREFERRED', 0.95),
-- Job 30 量化研究
(30, 137, '量化交易', '量化交易', 'REQUIRED', 1.30),
(30, 8, 'Python', 'Python', 'REQUIRED', 1.25),
(30, 66, 'Machine Learning', 'Machine Learning', 'REQUIRED', 1.20),
(30, 14, 'C++', 'C++', 'PREFERRED', 0.95),
(30, 144, 'Wind', 'Wind', 'PREFERRED', 0.90),
-- Job 31 新媒体运营
(31, 157, '新媒体运营', '新媒体运营', 'REQUIRED', 1.30),
(31, 158, '小红书运营', '小红书运营', 'REQUIRED', 1.25),
(31, 159, '抖音运营', '抖音运营', 'REQUIRED', 1.20),
(31, 183, '文案策划', '文案策划', 'REQUIRED', 1.15),
(31, 160, '公众号运营', '公众号运营', 'PREFERRED', 0.90),
(31, 238, '短视频剪辑', '短视频剪辑', 'PREFERRED', 0.95),
-- Job 32 跨境电商
(32, 164, '跨境电商', '跨境电商', 'REQUIRED', 1.30),
(32, 165, '亚马逊运营', '亚马逊运营', 'REQUIRED', 1.30),
(32, 243, '英语六级', '英语六级', 'REQUIRED', 1.15),
(32, 79, '数据分析', '数据分析', 'REQUIRED', 1.10),
(32, 166, 'TikTok运营', 'TikTok运营', 'PREFERRED', 0.95),
(32, 181, 'SEO/SEM', 'SEO/SEM', 'PREFERRED', 0.85),
-- Job 33 电商运营与增长
(33, 163, '电商运营', '电商运营', 'REQUIRED', 1.30),
(33, 168, '活动运营', '活动运营', 'REQUIRED', 1.20),
(33, 162, '用户增长', '用户增长', 'REQUIRED', 1.20),
(33, 79, '数据分析', '数据分析', 'REQUIRED', 1.10),
(33, 161, '社群运营', '社群运营', 'PREFERRED', 0.90),
(33, 180, '信息流投放', '信息流投放', 'PREFERRED', 0.90),
-- Job 34 品牌市场与PR
(34, 178, '品牌推广', '品牌推广', 'REQUIRED', 1.30),
(34, 179, '公关PR', '公关PR', 'REQUIRED', 1.20),
(34, 182, '活动策划', '活动策划', 'REQUIRED', 1.20),
(34, 183, '文案策划', '文案策划', 'REQUIRED', 1.15),
(34, 185, 'KOL投放', 'KOL投放', 'PREFERRED', 0.95),
(34, 184, '市场调研', '市场调研', 'PREFERRED', 0.90),
-- Job 35 信息流投放
(35, 180, '信息流投放', '信息流投放', 'REQUIRED', 1.30),
(35, 79, '数据分析', '数据分析', 'REQUIRED', 1.20),
(35, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10),
(35, 181, 'SEO/SEM', 'SEO/SEM', 'PREFERRED', 0.95),
(35, 158, '小红书运营', '小红书运营', 'PREFERRED', 0.90),
-- Job 36 HRBP 管培生
(36, 146, '招聘面试', '招聘面试', 'REQUIRED', 1.30),
(36, 147, 'HRBP', 'HRBP', 'REQUIRED', 1.25),
(36, 149, '员工关系', '员工关系', 'REQUIRED', 1.15),
(36, 150, '劳动法', '劳动法', 'REQUIRED', 1.15),
(36, 151, '培训开发', '培训开发', 'PREFERRED', 0.90),
(36, 152, 'OD组织发展', 'OD组织发展', 'PREFERRED', 0.90),
-- Job 37 薪酬绩效
(37, 148, '薪酬绩效', '薪酬绩效', 'REQUIRED', 1.30),
(37, 153, '社保公积金', '社保公积金', 'REQUIRED', 1.20),
(37, 150, '劳动法', '劳动法', 'REQUIRED', 1.15),
(37, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.15),
(37, 156, 'OKR/KPI', 'OKR/KPI', 'PREFERRED', 0.95),
-- Job 38 行政与总助
(38, 154, '行政管理', '行政管理', 'REQUIRED', 1.30),
(38, 155, '公文写作', '公文写作', 'REQUIRED', 1.20),
(38, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.20),
(38, 182, '活动策划', '活动策划', 'PREFERRED', 0.90),
-- Job 39 大客户销售
(39, 169, '大客户销售', '大客户销售', 'REQUIRED', 1.30),
(39, 171, '商务谈判', '商务谈判', 'REQUIRED', 1.25),
(39, 175, 'CRM', 'CRM', 'REQUIRED', 1.15),
(39, 174, '招投标', '招投标', 'PREFERRED', 0.95),
(39, 170, '商务拓展BD', '商务拓展BD', 'PREFERRED', 0.90),
-- Job 40 客户成功 CSM
(40, 172, '客户成功CSM', '客户成功CSM', 'REQUIRED', 1.30),
(40, 175, 'CRM', 'CRM', 'REQUIRED', 1.15),
(40, 241, '项目管理PMP', '项目管理PMP', 'PREFERRED', 0.95),
(40, 173, '售前技术支持', '售前技术支持', 'PREFERRED', 0.90),
-- Job 41 售前工程师
(41, 173, '售前技术支持', '售前技术支持', 'REQUIRED', 1.30),
(41, 174, '招投标', '招投标', 'REQUIRED', 1.20),
(41, 61, 'LLM', 'LLM', 'REQUIRED', 1.15),
(41, 171, '商务谈判', '商务谈判', 'REQUIRED', 1.10),
(41, 62, 'RAG', 'RAG', 'PREFERRED', 0.95),
(41, 2, 'Spring Boot', 'Spring Boot', 'PREFERRED', 0.90),
-- Job 42 硬件电路工程师
(42, 189, 'PCB设计', 'PCB设计', 'REQUIRED', 1.30),
(42, 190, 'Altium Designer', 'Altium Designer', 'REQUIRED', 1.25),
(42, 191, '模拟/数字电路', '模拟/数字电路', 'REQUIRED', 1.25),
(42, 187, 'STM32', 'STM32', 'PREFERRED', 0.95),
(42, 195, 'CAN总线', 'CAN总线', 'PREFERRED', 0.90),
-- Job 43 IC/FPGA
(43, 192, 'Verilog', 'Verilog', 'REQUIRED', 1.30),
(43, 193, 'FPGA', 'FPGA', 'REQUIRED', 1.30),
(43, 191, '模拟/数字电路', '模拟/数字电路', 'REQUIRED', 1.15),
(43, 80, 'Linux', 'Linux', 'PREFERRED', 0.90),
-- Job 44 嵌入式开发
(44, 186, '嵌入式系统', '嵌入式系统', 'REQUIRED', 1.30),
(44, 15, 'C', 'C', 'REQUIRED', 1.25),
(44, 187, 'STM32', 'STM32', 'REQUIRED', 1.20),
(44, 188, 'RTOS', 'RTOS', 'REQUIRED', 1.20),
(44, 195, 'CAN总线', 'CAN总线', 'REQUIRED', 1.15),
(44, 205, '新能源汽车三电', '新能源汽车三电', 'PREFERRED', 0.95),
-- Job 45 机械结构
(45, 200, '机械设计', '机械设计', 'REQUIRED', 1.30),
(45, 197, 'SolidWorks', 'SolidWorks', 'REQUIRED', 1.30),
(45, 196, 'AutoCAD', 'AutoCAD', 'REQUIRED', 1.20),
(45, 201, 'ANSYS', 'ANSYS', 'PREFERRED', 0.95),
(45, 198, 'UG/NX', 'UG/NX', 'PREFERRED', 0.90),
-- Job 46 电气PLC
(46, 199, 'PLC编程', 'PLC编程', 'REQUIRED', 1.30),
(46, 196, 'AutoCAD', 'AutoCAD', 'REQUIRED', 1.20),
(46, 191, '模拟/数字电路', '模拟/数字电路', 'PREFERRED', 0.90),
-- Job 47 质量管理
(47, 203, '质量管理QA/QC', '质量管理QA/QC', 'REQUIRED', 1.30),
(47, 204, 'ISO9001', 'ISO9001', 'REQUIRED', 1.25),
(47, 202, '精益生产', '精益生产', 'REQUIRED', 1.15),
(47, 205, '新能源汽车三电', '新能源汽车三电', 'PREFERRED', 0.95),
-- Job 48 采购管培生
(48, 206, '采购管理', '采购管理', 'REQUIRED', 1.30),
(48, 207, '供应链管理SCM', '供应链管理SCM', 'REQUIRED', 1.25),
(48, 132, 'ERP', 'ERP', 'REQUIRED', 1.15),
(48, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10),
(48, 211, 'PMC生产计划', 'PMC生产计划', 'PREFERRED', 0.90),
-- Job 49 仓储物流
(49, 208, '仓储物流WMS', '仓储物流WMS', 'REQUIRED', 1.30),
(49, 207, '供应链管理SCM', '供应链管理SCM', 'REQUIRED', 1.20),
(49, 79, '数据分析', '数据分析', 'REQUIRED', 1.10),
(49, 202, '精益生产', '精益生产', 'PREFERRED', 0.90),
-- Job 50 外贸跟单
(50, 209, '外贸跟单', '外贸跟单', 'REQUIRED', 1.30),
(50, 210, '报关报检', '报关报检', 'REQUIRED', 1.20),
(50, 243, '英语六级', '英语六级', 'REQUIRED', 1.20),
(50, 207, '供应链管理SCM', '供应链管理SCM', 'PREFERRED', 0.90),
-- Job 51 临床 CRA
(51, 212, '临床研究CRA/CRC', '临床研究CRA/CRC', 'REQUIRED', 1.30),
(51, 213, 'GCP规范', 'GCP规范', 'REQUIRED', 1.25),
(51, 243, '英语六级', '英语六级', 'PREFERRED', 0.95),
-- Job 52 生物医药研发
(52, 215, '生物医药研发', '生物医药研发', 'REQUIRED', 1.30),
(52, 216, 'HPLC', 'HPLC', 'REQUIRED', 1.25),
(52, 214, 'GMP规范', 'GMP规范', 'REQUIRED', 1.20),
(52, 226, '学术写作', '学术写作', 'PREFERRED', 0.90),
-- Job 53 医疗器械注册
(53, 217, '医疗器械注册', '医疗器械注册', 'REQUIRED', 1.30),
(53, 214, 'GMP规范', 'GMP规范', 'REQUIRED', 1.20),
(53, 220, '医药学术推广', '医药学术推广', 'PREFERRED', 0.95),
(53, 219, '执业药师', '执业药师', 'PREFERRED', 0.90),
-- Job 54 学科教师
(54, 221, '教师资格证', '教师资格证', 'REQUIRED', 1.30),
(54, 222, '学科教学', '学科教学', 'REQUIRED', 1.30),
(54, 223, '课程研发', '课程研发', 'REQUIRED', 1.20),
(54, 224, '教务运营', '教务运营', 'PREFERRED', 0.90),
-- Job 55 编程讲师
(55, 8, 'Python', 'Python', 'REQUIRED', 1.25),
(55, 222, '学科教学', '学科教学', 'REQUIRED', 1.25),
(55, 223, '课程研发', '课程研发', 'REQUIRED', 1.20),
(55, 61, 'LLM', 'LLM', 'PREFERRED', 0.95),
-- Job 56 科研助理
(56, 225, 'SPSS', 'SPSS', 'REQUIRED', 1.25),
(56, 226, '学术写作', '学术写作', 'REQUIRED', 1.25),
(56, 79, '数据分析', '数据分析', 'REQUIRED', 1.15),
(56, 69, 'Pandas', 'Pandas', 'PREFERRED', 0.95),
(56, 243, '英语六级', '英语六级', 'PREFERRED', 0.90),
-- Job 57 PMO
(57, 241, '项目管理PMP', '项目管理PMP', 'REQUIRED', 1.30),
(57, 104, '产品设计', '产品设计', 'REQUIRED', 1.15),
(57, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10),
-- Job 58 视觉剪辑
(58, 234, 'Premiere Pro', 'Premiere Pro', 'REQUIRED', 1.30),
(58, 235, 'After Effects', 'After Effects', 'REQUIRED', 1.20),
(58, 238, '短视频剪辑', '短视频剪辑', 'REQUIRED', 1.25),
(58, 107, 'Photoshop', 'Photoshop', 'REQUIRED', 1.15),
(58, 236, 'Illustrator', 'Illustrator', 'PREFERRED', 0.90),
(58, 237, 'C4D/Blender', 'C4D/Blender', 'PREFERRED', 0.90),
-- Job 59 企业法务
(59, 227, '法律职业资格', '法律职业资格', 'REQUIRED', 1.30),
(59, 228, '合同审查', '合同审查', 'REQUIRED', 1.30),
(59, 229, '企业合规', '企业合规', 'REQUIRED', 1.20),
(59, 230, '知识产权', '知识产权', 'PREFERRED', 0.95),
(59, 150, '劳动法', '劳动法', 'PREFERRED', 0.90),
-- Job 60 管理咨询
(60, 232, '管理咨询', '管理咨询', 'REQUIRED', 1.30),
(60, 233, '商业分析', '商业分析', 'REQUIRED', 1.25),
(60, 135, '行业研究', '行业研究', 'REQUIRED', 1.20),
(60, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.15),
(60, 184, '市场调研', '市场调研', 'PREFERRED', 0.95),
-- Job 61 BIM建筑造价
(61, 239, 'Revit BIM', 'Revit BIM', 'REQUIRED', 1.30),
(61, 240, '广联达造价', '广联达造价', 'REQUIRED', 1.30),
(61, 196, 'AutoCAD', 'AutoCAD', 'REQUIRED', 1.20),
-- Job 62 全媒体编导
(62, 183, '文案策划', '文案策划', 'REQUIRED', 1.25),
(62, 238, '短视频剪辑', '短视频剪辑', 'REQUIRED', 1.25),
(62, 157, '新媒体运营', '新媒体运营', 'REQUIRED', 1.20),
(62, 234, 'Premiere Pro', 'Premiere Pro', 'PREFERRED', 0.95),
-- Job 63 AI PM
(63, 104, '产品设计', '产品设计', 'REQUIRED', 1.30),
(63, 61, 'LLM', 'LLM', 'REQUIRED', 1.25),
(63, 105, 'Axure', 'Axure', 'REQUIRED', 1.15),
(63, 106, 'Figma', 'Figma', 'PREFERRED', 0.95),
(63, 62, 'RAG', 'RAG', 'PREFERRED', 0.95),
-- Job 64 客户服务主管
(64, 177, '客户服务', '客户服务', 'REQUIRED', 1.30),
(64, 175, 'CRM', 'CRM', 'REQUIRED', 1.20),
(64, 208, '仓储物流WMS', '仓储物流WMS', 'PREFERRED', 0.95),
(64, 242, 'Office办公', 'Office办公', 'REQUIRED', 1.10);

-- 10. 新增 2 个非 IT 跨行业示范学生账号与简历（方便跨行业推荐演练）
INSERT IGNORE INTO `sys_user` (`id`, `username`, `password_hash`, `role`, `real_name`, `phone`, `email`, `company_id`, `hr_title`, `status`) VALUES
(9, 'student5', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'STUDENT', '林晓雯', '13922180005', 'lin.xw@nfu.edu.cn', NULL, '', 1),
(10, 'student6', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'STUDENT', '周子航', '13922180006', 'zhou.zh@nfu.edu.cn', NULL, '', 1);

INSERT IGNORE INTO `resume` (`id`, `user_id`, `title`, `is_default`, `is_public`, `candidate_name`, `gender`, `age`, `phone`, `email`, `current_city`, `highest_degree_level`, `highest_degree_name`, `graduation_year`, `total_exp_years`, `expected_position`, `expected_city`, `expected_salary_min`, `expected_salary_max`, `job_type`, `self_summary`, `certificates_json`, `semantic_tags_json`, `profile_summary`, `completeness_score`) VALUES
(5, 9, '财务会计与审计方向校招简历', 1, 1, '林晓雯', '女', 22, '13922180005', 'lin.xw@nfu.edu.cn', '广州', 2, '本科', 2027, 0.5, '财务会计/审计助理', '广州', 8, 12, 'CAMPUS',
 '会计学专业应届本科生，已考取初级会计师并通过 CPA 会计与审计两科，具备会计师事务所年报审计与企业全盘账务实习经验。',
 '["初级会计师","CPA通过2科(会计/审计)","英语六级(CET-6)"]',
 '["财务会计","审计实务","纳税申报","用友金蝶","CPA"]',
 '会计学本科应届生，具备事务所年报审计实习经验，熟悉会计核算、纳税申报、财务报表与用友/金蝶软件。', 91),
(6, 10, '新媒体与跨境电商运营校招简历', 1, 1, '周子航', '男', 22, '13922180006', 'zhou.zh@nfu.edu.cn', '广州', 2, '本科', 2027, 0.6, '新媒体运营/跨境电商运营', '广州', 9, 14, 'CAMPUS',
 '市场营销专业本科应届生，擅长小红书/抖音爆文内容策划与 Amazon/TikTok 跨境选品推广，个人运营小红书账号粉丝 3.2 万。',
 '["英语六级(CET-6)","全国大学生广告艺术大赛省一等奖"]',
 '["新媒体运营","小红书运营","跨境电商","文案策划","数据分析"]',
 '市场营销本科应届生，具备小红书爆文起号与跨境电商实习经验，熟悉内容策划、短视频剪辑与投放数据分析。', 90);

INSERT IGNORE INTO `resume_education` (`resume_id`, `school_name`, `major`, `degree_level`, `degree_name`, `start_date`, `end_date`, `gpa_or_rank`, `description`) VALUES
(5, '广州南方学院', '会计学', 2, '本科', '2023-09', '2027-06', 'GPA 3.75/4.0 (前8%)', '主修中级财务会计、审计学、税法、财务管理与管理会计。'),
(6, '广州南方学院', '市场营销', 2, '本科', '2023-09', '2027-06', 'GPA 3.6/4.0', '主修新媒体营销、消费心理学、跨境电商实务与广告策划。');

INSERT IGNORE INTO `resume_experience` (`resume_id`, `company_name`, `job_title`, `industry`, `start_date`, `end_date`, `is_internship`, `description`) VALUES
(5, '广州中审华诚会计师事务所', '审计实习生', '财会审计', '2026-01', '2026-06', 1, '参与 4 家制造业企业年度财务报表审计，独立编制货币资金、应收账款与费用科目底稿，核对发函 120+ 份并协助完成纳税调整测算。'),
(6, '广州星耀品牌电商有限公司', '新媒体与电商运营实习生', '电商零售', '2026-03', '2026-09', 1, '负责品牌小红书与抖音账号日更内容，产出 6 篇万赞种草笔记，带动天猫店铺自然搜索流量提升 42%，并协助 Amazon 欧美站点 Listing 文案优化。');

INSERT IGNORE INTO `resume_project` (`resume_id`, `project_name`, `role_name`, `tech_stack`, `start_date`, `end_date`, `description`, `achievements`) VALUES
(5, '制造业集团业财一体化成本核算与税务合规分析项目', '核心成员', '用友, 金蝶, Excel, 财务报表, 纳税申报, 财务分析', '2026-03', '2026-06',
 '梳理某制造企业生产成本归集与发票进销项核对流程，使用 Excel 函数与透视表搭建月度毛利差异分析模板。',
 '月度结账核对耗时缩短 30%，发现并纠正 3 处进项税额抵扣风险。'),
(6, '国货美妆品牌 618 小红书种草与 TikTok 出海营销战役', '运营策划', '小红书运营, 抖音运营, 文案策划, Premiere Pro, 亚马逊运营, 数据分析', '2026-04', '2026-07',
 '围绕 618 大促搭建 KOC 达人种草矩阵，撰写 40+ 条种草脚本并剪辑信息流短视频素材，结合数据复盘优化投放 ROI。',
 '单月话题曝光 280 万+，投放 ROI 由 1.8 提升至 3.1。');

INSERT IGNORE INTO `resume_skill` (`resume_id`, `skill_id`, `raw_name`, `normalized_name`, `category`, `proficiency`, `weight`) VALUES
-- Resume 5 财务会计
(5, 120, '会计核算', '会计核算', 'ACCOUNTING', '熟练', 1.25),
(5, 125, '审计实务', '审计实务', 'ACCOUNTING', '熟练', 1.20),
(5, 124, '纳税申报', '纳税申报', 'ACCOUNTING', '熟练', 1.20),
(5, 134, '财务报表', '财务报表', 'ACCOUNTING', '熟练', 1.20),
(5, 122, '财务分析', '财务分析', 'ACCOUNTING', '熟悉', 1.15),
(5, 127, '初级会计师', '初级会计师', 'ACCOUNTING', '精通', 1.10),
(5, 126, 'CPA', 'CPA', 'ACCOUNTING', '熟悉', 1.20),
(5, 129, '用友', '用友', 'ACCOUNTING', '熟练', 1.15),
(5, 130, '金蝶', '金蝶', 'ACCOUNTING', '熟悉', 1.10),
(5, 242, 'Office办公', 'Office办公', 'GENERAL', '精通', 1.15),
-- Resume 6 新媒体与跨境电商
(6, 157, '新媒体运营', '新媒体运营', 'OPERATION', '精通', 1.25),
(6, 158, '小红书运营', '小红书运营', 'OPERATION', '精通', 1.25),
(6, 159, '抖音运营', '抖音运营', 'OPERATION', '熟练', 1.20),
(6, 183, '文案策划', '文案策划', 'MARKETING', '熟练', 1.15),
(6, 164, '跨境电商', '跨境电商', 'OPERATION', '熟悉', 1.20),
(6, 165, '亚马逊运营', '亚马逊运营', 'OPERATION', '熟悉', 1.15),
(6, 238, '短视频剪辑', '短视频剪辑', 'MEDIA_ARCH', '熟练', 1.15),
(6, 79, '数据分析', '数据分析', 'AI_DATA', '熟悉', 1.10),
(6, 243, '英语六级', '英语六级', 'GENERAL', '熟练', 1.10);
