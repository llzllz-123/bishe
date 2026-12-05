-- ============================================================================
-- 阶段四演示种子数据：投递记录、面试日程时间线与推荐转化漏斗行为数据（幂等）
-- ============================================================================
USE `resume_match_db`;

INSERT IGNORE INTO `job_application` (
  `job_id`, `resume_id`, `student_user_id`, `hr_user_id`, `match_score_snapshot`,
  `status`, `interview_time`, `interview_location`, `interview_note`,
  `student_confirm_status`, `hr_remark`, `timeline_json`
) VALUES
(3, 1, 5, 2, 85.20, 'INTERVIEW', '2026-12-10 14:30:00',
 '腾讯会议 628-991-304（Java后端技术一面）',
 '请提前5分钟入会，重点交流 Spring Boot、Redis 缓存与简历解析项目架构。',
 'NONE', '技术栈非常契合，建议直接进入一面',
 '[{"time":"2026-12-03 10:15","status":"PENDING","actor":"李同学","note":"投递简历《Java与AI全栈方向校招简历》，系统六维匹配快照 85.2 分"},{"time":"2026-12-04 09:30","status":"SCREENED","actor":"陈经理","note":"HR 初筛通过，技术栈与实习经历符合岗位要求"},{"time":"2026-12-05 10:00","status":"INTERVIEW","actor":"陈经理","note":"发出面试邀请：时间 2026-12-10 14:30，地点/链接：腾讯会议 628-991-304（Java后端技术一面）"}]'),

(9, 1, 5, 2, 86.40, 'SCREENED', NULL, '', '', 'NONE', '全栈前后端匹配度高，已通过初筛待排期',
 '[{"time":"2026-12-04 11:20","status":"PENDING","actor":"李同学","note":"投递简历《Java与AI全栈方向校招简历》，系统六维匹配快照 86.4 分"},{"time":"2026-12-05 09:10","status":"SCREENED","actor":"陈经理","note":"HR 初筛通过，进入复核/面试安排环节"}]'),

(4, 2, 6, 2, 91.50, 'OFFER', '2026-12-02 15:00:00', '广州市海珠区琶洲保利发展广场18楼会议室B',
 '现场终面已完成', 'CONFIRMED', 'Vue 3 与 ECharts 实战扎实，已发出校招录用意向书',
 '[{"time":"2026-11-28 14:00","status":"PENDING","actor":"张雨桐","note":"投递简历《Vue 3 前端与数据可视化校招简历》，系统六维匹配快照 91.5 分"},{"time":"2026-11-29 10:00","status":"SCREENED","actor":"陈经理","note":"HR 初筛通过"},{"time":"2026-11-30 16:00","status":"INTERVIEW","actor":"陈经理","note":"发出面试邀请：2026-12-02 15:00 现场面试"},{"time":"2026-12-01 09:20","status":"INTERVIEW_CONFIRMED","actor":"张雨桐","note":"学生已确认准时参加面试"},{"time":"2026-12-04 17:30","status":"OFFER","actor":"陈经理","note":"恭喜！HR 已发送录用（Offer）意向"}]'),

(5, 3, 7, 3, 92.80, 'INTERVIEW', '2026-12-11 10:00:00',
 '飞书视频会议（NLP/RAG 算法一面）',
 '请准备 BGE-M3 检索重排实验思路与代码讲解。',
 'CONFIRMED', '硕士课题方向与岗位完全一致',
 '[{"time":"2026-12-02 16:10","status":"PENDING","actor":"王浩然","note":"投递简历《Python与NLP大模型方向简历》，系统六维匹配快照 92.8 分"},{"time":"2026-12-03 11:00","status":"INTERVIEW","actor":"林总监","note":"发出面试邀请：时间 2026-12-11 10:00"},{"time":"2026-12-04 08:45","status":"INTERVIEW_CONFIRMED","actor":"王浩然","note":"学生已确认准时参加面试"}]'),

(26, 5, 9, 2, 90.34, 'SCREENED', NULL, '', '', 'NONE', '已过 CPA 两科且有事务所实习经验，优先安排面试',
 '[{"time":"2026-12-04 15:00","status":"PENDING","actor":"林晓雯","note":"投递简历《财务会计与审计方向校招简历》，系统六维匹配快照 90.3 分"},{"time":"2026-12-05 11:15","status":"SCREENED","actor":"陈经理","note":"HR 初筛通过，进入复核/面试安排环节"}]'),

(31, 6, 10, 2, 88.94, 'PENDING', NULL, '', '', 'NONE', '',
 '[{"time":"2026-12-05 11:40","status":"PENDING","actor":"周子航","note":"投递简历《新媒体与跨境电商运营校招简历》，系统六维匹配快照 88.9 分"}]');

INSERT IGNORE INTO `user_job_behavior` (`user_id`, `job_id`, `action`) VALUES
(5, 1, 'VIEW'), (5, 1, 'FAVORITE'),
(5, 2, 'VIEW'), (5, 2, 'FAVORITE'),
(5, 3, 'VIEW'), (5, 3, 'APPLY'),
(5, 9, 'VIEW'), (5, 9, 'APPLY'),
(6, 4, 'VIEW'), (6, 4, 'FAVORITE'), (6, 4, 'APPLY'),
(7, 5, 'VIEW'), (7, 5, 'FAVORITE'), (7, 5, 'APPLY'),
(7, 2, 'VIEW'), (7, 2, 'FAVORITE'),
(9, 25, 'VIEW'), (9, 25, 'FAVORITE'),
(9, 26, 'VIEW'), (9, 26, 'APPLY'),
(10, 31, 'VIEW'), (10, 31, 'FAVORITE'), (10, 31, 'APPLY'),
(10, 32, 'VIEW'), (10, 32, 'FAVORITE');

UPDATE `job` SET `apply_count` = GREATEST(`apply_count`, 1) WHERE `id` IN (3, 4, 5, 9, 26, 31);
