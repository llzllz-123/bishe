-- ============================================================================
-- 演示种子数据：企业、三端测试账号、真实风格脱敏岗位、示范简历与技能
-- 默认测试密码均为: 123456 (将在后端首次启动由 DataInitializer 统一写入有效 BCrypt 哈希，
-- 以下使用标准 BCrypt($2a$10$) 对应 123456)
-- ============================================================================
USE `resume_match_db`;

-- 企业数据（参考 51job 真实结构，脱敏模拟大湾区与一线城市科技企业）
INSERT INTO `company` (`id`, `name`, `short_name`, `industry`, `company_type`, `company_size`, `city`, `address`, `description`) VALUES
(1, '广州星云数科信息技术有限公司', '星云数科', '互联网/软件服务', '民营', '500-1000人', '广州', '广州市天河区科韵路软件园A座', '专注企业级云原生平台、AI智能应用与金融科技解决方案的高新技术企业。'),
(2, '深圳极光智联科技有限公司', '极光智联', '人工智能/大模型', '上市公司', '1000人以上', '深圳', '深圳市南山区高新南九道科技生态园', '深耕大语言模型行业落地、智能检索与多模态文档理解，核心研发团队来自顶尖高校与一线大厂。'),
(3, '广州南湾互动娱乐科技有限公司', '南湾互娱', '互联网/游戏与社交', '民营', '150-500人', '广州', '广州市海珠区琶洲互联网创新集聚区', '聚焦高并发社交互动、数据中台与移动端跨平台应用研发。'),
(4, '杭州云帆电商数据有限公司', '云帆数据', '电子商务/大数据', '民营', '500-1000人', '杭州', '杭州市余杭区未来科技城', '提供智能供应链、实时数仓、推荐引擎与全渠道电商数字化产品。'),
(5, '上海凌峰金融科技有限公司', '凌峰金科', '金融科技/企业服务', '合资', '150-500人', '上海', '上海市浦东新区张江高科技园区', '服务银行与券商的分布式核心账务、风控建模与自动化测试平台厂商。'),
(6, '广州穗安网络科技有限公司', '穗安科技', '信息安全/云计算', '国企', '500-1000人', '广州', '广州市番禺区大学城青蓝街', '面向高校、政务与企业的云安全运营、渗透测试与 DevSecOps 服务商。');

-- 测试账号 (密码统一为 123456，后端启动时 DataInitializer 会自动确保密码哈希正确)
INSERT INTO `sys_user` (`id`, `username`, `password_hash`, `role`, `real_name`, `phone`, `email`, `company_id`, `hr_title`, `status`) VALUES
(1, 'admin', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ADMIN', '系统管理员', '13800000001', 'admin@campusmatch.edu.cn', NULL, '平台运维主管', 1),
(2, 'hr_gz', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'HR', '陈经理', '13800000002', 'hr.chen@xingyun.cn', 1, '高级技术招聘经理', 1),
(3, 'hr_sz', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'HR', '林总监', '13800000003', 'hr.lin@aurora-ai.cn', 2, 'AI 研发招聘负责人', 1),
(4, 'hr_hz', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'HR', '周主管', '13800000004', 'hr.zhou@yunfan.cn', 4, '校招项目负责人', 1),
(5, 'student1', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'STUDENT', '李同学', '13922180001', 'li.student@nfu.edu.cn', NULL, '', 1),
(6, 'student2', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'STUDENT', '张雨桐', '13922180002', 'zhang.yt@nfu.edu.cn', NULL, '', 1),
(7, 'student3', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'STUDENT', '王浩然', '13922180003', 'wang.hr@nfu.edu.cn', NULL, '', 1),
(8, 'student4', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'STUDENT', '陈思琪', '13922180004', 'chen.sq@nfu.edu.cn', NULL, '', 1);

-- 演示岗位数据（24 个覆盖校招/实习/社招与 8 大高校热门方向，参考 51job 真实 JD 结构）
INSERT INTO `job` (`id`, `company_id`, `hr_user_id`, `title`, `job_type`, `category`, `city`, `district`, `address`, `salary_min`, `salary_max`, `salary_months`, `degree_level`, `degree_name`, `exp_min_years`, `exp_max_years`, `exp_label`, `welfare_tags_json`, `description`, `requirements`, `semantic_tags_json`, `status`) VALUES
(1, 1, 2, 'Java后端开发工程师（2027届校招）', 'CAMPUS', '后端开发', '广州', '天河区', '科韵路软件园A座12楼', 12, 18, 14, 2, '本科', 0, 1, '应届生/校招', '["14薪","五险一金","弹性打卡","餐补","导师一对一"]',
 '1. 参与公司核心 SaaS 平台及智能业务中台的后端微服务设计与研发；\n2. 负责业务模块接口开发、SQL 调优、Redis 缓存设计与稳定性保障；\n3. 与前端、产品协作完成需求评审、联调及上线交付。',
 '1. 计算机、软件工程等相关专业本科及以上学历；\n2. 扎实掌握 Java 基础、集合、多线程及 JVM 原理；\n3. 熟练使用 Spring Boot、MyBatis-Plus、MySQL、Redis，熟悉 RESTful API 与 JWT 鉴权；\n4. 了解 Docker、Linux 或消息队列（RabbitMQ/Kafka）者优先；有 Spring AI 或大模型应用项目经验加分。',
 '["Java后端","Spring Boot","高可用中台","校招友好"]', 'PUBLISHED'),

(2, 2, 3, 'AI应用开发工程师（Java/Spring AI 方向）', 'CAMPUS', '算法与AI', '深圳', '南山区', '科技生态园9栋B座', 16, 24, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","AI算力补贴","周末双休","年度体检","六险一金"]',
 '1. 基于 Spring Boot + Spring AI 构建企业知识库 RAG、智能文档解析与 Agent 工作流平台；\n2. 负责 Embedding 向量化检索、Prompt Engineering 编排、JSON 结构化输出校验与降级容错；\n3. 持续优化大模型调用延迟与 Token 成本，沉淀可复用的 AI 中间件。',
 '1. 本科及以上学历，熟悉 Java 或 Python 至少一门主力开发语言；\n2. 熟悉 Spring Boot、Redis、MySQL，具备前后端联调经验；\n3. 了解 LLM、RAG、Embedding 语义检索、Prompt Engineering 或 OCR 文档解析者优先；\n4. 有完整 AI 毕业设计或开源 Agent 项目经验优先录用。',
 '["Spring AI","LLM应用","RAG","文档解析","Embedding"]', 'PUBLISHED'),

(3, 1, 2, 'Java开发实习生（可转正）', 'INTERN', '后端开发', '广州', '天河区', '科韵路软件园A座12楼', 4, 6, 12, 2, '本科', 0, 1, '在校生/实习', '["转正机会","免费下午茶","租房补贴","导师带教"]',
 '1. 协助团队完成后台管理系统接口开发、单元测试编写和 Bug 修复；\n2. 参与文档解析与数据统计模块研发，学习企业级代码规范与 Git 协作流程。',
 '1. 2027 届或 2028 届本科在读，每周可出勤 4 天以上；\n2. 熟悉 Java、Spring Boot、MySQL、Git 基本使用；\n3. 了解 Redis、Vue 3 或 Linux 常用命令加分。',
 '["Java实习","Spring Boot","可转正","广州天河"]', 'PUBLISHED'),

(4, 3, 2, '前端开发工程师（Vue 3 / TypeScript）', 'CAMPUS', '前端开发', '广州', '海珠区', '琶洲保利发展广场', 11, 16, 14, 2, '本科', 0, 1, '应届生/校招', '["14薪","周末双休","扁平管理","带薪年假"]',
 '1. 负责公司数据可视化平台与招聘运营中台的前端架构搭建与页面开发；\n2. 使用 Vue 3 + TypeScript + Element Plus + ECharts 打造高流畅度交互体验；\n3. 优化首屏加载性能，封装通用表格、表单和可视化组件。',
 '1. 本科及以上学历，计算机相关专业优先；\n2. 熟练掌握 HTML5、CSS3、JavaScript(ES6+)、TypeScript、Vue 3、Pinia 与 Vite；\n3. 熟悉 Element Plus、Axios 与 ECharts 数据可视化开发；\n4. 了解 Node.js、Tailwind CSS 或前端工程化构建优化加分。',
 '["Vue 3","TypeScript","ECharts可视化","中后台前端"]', 'PUBLISHED'),

(5, 2, 3, '大模型算法实习生（NLP / RAG）', 'INTERN', '算法与AI', '深圳', '南山区', '科技生态园9栋A座', 6, 9, 12, 3, '硕士', 0, 1, '在校生/实习', '["高薪实习","顶会发表支持","算力充足","可转正"]',
 '1. 参与中文语义 Embedding 模型评测、混合检索（BM25+向量）与重排算法优化；\n2. 研究简历解析与人岗双边匹配中的冷启动与可解释推荐方法；\n3. 编写自动化评测脚本，跟踪 Precision@K、NDCG@K 等核心指标。',
 '1. 硕士及以上学历在读（优秀本科生有论文或竞赛奖项亦可）；\n2. 熟练使用 Python、PyTorch、NLP 常用工具，熟悉 Embedding、RAG 与 LLM 微调/推理；\n3. 熟悉 FastAPI 或 Milvus 向量检索加分。',
 '["NLP","RAG","Embedding","PyTorch","推荐评测"]', 'PUBLISHED'),

(6, 4, 4, 'Python后端与AI工程开发工程师', 'CAMPUS', '后端开发', '杭州', '余杭区', '未来科技城EFC欧美金融城', 14, 20, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","餐补交通补","技术氛围好","五险一金"]',
 '1. 使用 FastAPI 构建智能客服、文档 OCR 提取与商品推荐服务接口；\n2. 设计异步任务队列与 Redis 缓存层，支撑高并发推理请求调度；\n3. 协同算法团队将模型服务工程化落地。',
 '1. 本科及以上学历，精通 Python，熟练使用 FastAPI/Django、MySQL、Redis；\n2. 熟悉 Docker、Linux 部署及 RESTful API 设计；\n3. 有 LLM、LangChain、OCR 或推荐系统经验优先。',
 '["Python","FastAPI","AI工程化","异步任务"]', 'PUBLISHED'),

(7, 4, 4, '数据分析师（校招）', 'CAMPUS', '数据分析', '杭州', '余杭区', '未来科技城EFC', 10, 15, 14, 2, '本科', 0, 1, '应届生/校招', '["14薪","周末双休","团建丰富","免费健身房"]',
 '1. 负责平台用户增长、投递转化漏斗及推荐效果指标体系搭建；\n2. 通过 SQL、Python(Pandas) 进行专题分析，输出业务洞察与策略优化建议；\n3. 使用 Tableau/Power BI 或 ECharts 维护核心经营看板。',
 '1. 本科及以上学历，统计学、数学、计算机、信息管理相关专业；\n2. 精通 SQL，熟练使用 Python（Pandas/NumPy）与 Excel；\n3. 熟悉数据分析方法论，有 Hive、Tableau、Power BI 或 A/B 实验经验优先。',
 '["数据分析","SQL","Pandas","指标体系","商业洞察"]', 'PUBLISHED'),

(8, 5, 4, 'Java高级后端开发工程师（分布式架构）', 'FULLTIME', '后端开发', '上海', '浦东新区', '张江高科软件园', 25, 38, 16, 2, '本科', 3, 7, '3-7年', '["16薪","补充医疗","带薪年假15天","定期体检"]',
 '1. 主导金融级分布式核心系统架构演进、高并发交易链路优化与容量治理；\n2. 解决复杂分布式事务、消息积压、JVM 调优与慢 SQL 性能瓶颈；\n3. 指导初中级工程师进行代码评审与技术攻关。',
 '1. 计算机相关专业本科及以上，3 年以上大型 Java 服务端实战经验；\n2. 精通 Java、Spring Boot、Spring Cloud、MySQL 底层原理、Redis、Kafka/RocketMQ；\n3. 具备高并发、分布式系统架构与 Kubernetes 容器化治理经验。',
 '["资深Java","高并发","分布式架构","Spring Cloud","Kafka"]', 'PUBLISHED'),

(9, 1, 2, '全栈开发工程师（Spring Boot + Vue 3）', 'CAMPUS', '后端开发', '广州', '天河区', '科韵路软件园A座12楼', 13, 19, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","弹性工作","扁平团队","项目奖金"]',
 '1. 独立负责中小型企业应用与 AI 工具系统的前后端开发与上线维护；\n2. 后端基于 Spring Boot + MyBatis-Plus + MySQL + Redis，前端基于 Vue 3 + Element Plus；\n3. 参与技术选型、接口文档维护与自动化部署。',
 '1. 本科及以上学历，具备完整前后端分离项目独立交付经验；\n2. 熟练掌握 Java、Spring Boot、MySQL、Redis 以及 Vue 3、TypeScript、Axios；\n3. 熟悉 Docker、Nginx、Linux 部署及 Git 工作流者优先。',
 '["全栈开发","Spring Boot","Vue 3","独立交付"]', 'PUBLISHED'),

(10, 5, 4, '软件测试开发工程师（自动化/性能）', 'CAMPUS', '软件测试', '上海', '浦东新区', '张江高科软件园', 12, 17, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","周末双休","全额五险一金","技能培训"]',
 '1. 负责核心 Web 与 API 系统的测试方案设计、用例编写及缺陷跟踪；\n2. 基于 Python(Pytest)/Playwright/Selenium 搭建 UI 与接口自动化测试回归流水线；\n3. 使用 JMeter 进行高并发压测，定位接口 P95 响应瓶颈。',
 '1. 本科及以上学历，掌握软件测试基础理论、SQL 与 Linux 常用命令；\n2. 熟悉 Python 或 Java，能独立编写自动化测试脚本；\n3. 熟悉 Postman、JMeter、Playwright/Selenium、CI/CD(Jenkins) 者优先。',
 '["测试开发","自动化测试","Pytest","JMeter","Playwright"]', 'PUBLISHED'),

(11, 3, 2, 'Go语言后端开发工程师', 'CAMPUS', '后端开发', '广州', '海珠区', '琶洲保利发展广场', 14, 21, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","餐补","MacBook办公","弹性打卡"]',
 '1. 负责高并发实时互动、网关服务与推送系统的 Golang 研发与性能优化；\n2. 设计基于 Redis、Kafka、MySQL 的高吞吐数据存储与缓存架构。',
 '1. 本科及以上学历，熟悉 Go 语言并发模型（Goroutine/Channel）与 Gin 框架；\n2. 扎实掌握计算机网络、操作系统、数据结构与算法；\n3. 熟悉 MySQL、Redis、Docker、gRPC 或 Linux 性能排查者优先。',
 '["Go语言","高并发","Gin","云原生"]', 'PUBLISHED'),

(12, 6, 2, 'DevOps / 运维开发工程师', 'CAMPUS', '运维与安全', '广州', '番禺区', '大学城青蓝街信息枢纽楼', 11, 16, 13, 2, '本科', 0, 2, '应届/1-2年', '["国企稳定","六险二金","大学城班车","双休"]',
 '1. 负责公司业务系统容器化改造、CI/CD 自动化发布流水线与日志监控体系建设；\n2. 维护 Linux 服务器集群、Nginx 反向代理、MySQL/Redis 高可用与备份策略。',
 '1. 本科及以上学历，熟练掌握 Linux、Shell、Docker、Nginx 与 Git；\n2. 熟悉 Jenkins/CI/CD、Kubernetes 或 Prometheus 监控者优先；\n3. 了解网络安全基础或 Python 自动化脚本开发加分。',
 '["DevOps","Docker","Linux","CI/CD","大学城附近"]', 'PUBLISHED'),

(13, 2, 3, '前端开发实习生（React / Vue）', 'INTERN', '前端开发', '深圳', '南山区', '科技生态园9栋B座', 4, 7, 12, 2, '本科', 0, 1, '在校生/实习', '["高转正率","大厂导师","三餐补贴","双休"]',
 '1. 参与 AI 工作台与文档审核工具页面开发，实现 PDF 预览、表单校验和进度展示交互；\n2. 与后端对接 RESTful 接口并优化交互细节。',
 '1. 本科及以上在读，熟悉 JavaScript、TypeScript、Vue 3 或 React；\n2. 熟悉 HTML5/CSS3、Axios、Vite，有作品集或 GitHub 项目链接加分。',
 '["前端实习","Vue/React","AI工作台","可转正"]', 'PUBLISHED'),

(14, 3, 2, 'AI产品经理（校招）', 'CAMPUS', '产品经理', '广州', '海珠区', '琶洲保利发展广场', 12, 18, 14, 2, '本科', 0, 1, '应届生/校招', '["14薪","周末双休","零食不限量","晋升清晰"]',
 '1. 负责智能招聘、简历诊断与 AI 助手产品的需求调研、PRD 撰写与原型设计；\n2. 拆解大模型业务边界，协同研发与算法优化推荐可解释性与转化率；\n3. 跟踪上线核心数据指标，驱动版本快速迭代。',
 '1. 本科及以上学历，具备优秀逻辑思维、同理心与跨部门沟通能力；\n2. 熟练使用 Axure、Figma、Excel 及基础 SQL 数据查询；\n3. 深度体验并研究过 LLM、Agent、RAG 或招聘类产品者优先。',
 '["AI产品经理","PRD","Axure","Figma","数据分析"]', 'PUBLISHED'),

(15, 6, 2, '网络安全工程师（渗透与安全运维）', 'CAMPUS', '运维与安全', '广州', '番禺区', '大学城青蓝街信息枢纽楼', 12, 17, 13, 2, '本科', 0, 2, '应届/1-2年', '["六险二金","周末双休","证书补贴","国企平台"]',
 '1. 负责 Web 应用漏洞扫描、代码安全审计、越权防护与渗透测试；\n2. 协助研发完善 JWT 认证安全、文件上传校验、敏感数据脱敏与合规整改。',
 '1. 信息安全、网络空间安全、计算机相关专业本科及以上；\n2. 熟悉常见 Web 安全漏洞原理（SQL注入、XSS、越权、路径穿越）与防护手段；\n3. 熟悉 Linux、计算机网络、Python 脚本，有 CTF 获奖经历加分。',
 '["网络安全","渗透测试","安全审计","国企"]', 'PUBLISHED'),

(16, 4, 4, '大数据开发工程师（Spark / Flink）', 'CAMPUS', '数据分析', '杭州', '余杭区', '未来科技城EFC', 15, 22, 15, 2, '本科', 0, 2, '应届/1-2年', '["15薪","技术大牛带队","餐补","年终奖"]',
 '1. 负责企业级数仓分层建模、离线 ETL 与实时行为特征管道研发；\n2. 为推荐系统提供高时效性的用户行为特征和岗位统计指标。',
 '1. 本科及以上学历，熟悉 Java/Python/SQL；\n2. 熟悉 Hadoop、Hive、Spark、Flink 或 Kafka 等大数据组件；\n3. 熟悉 ClickHouse 或 MySQL 性能调优优先。',
 '["大数据开发","Spark","Flink","Hive","数仓"]', 'PUBLISHED'),

(17, 2, 3, '计算机视觉 / OCR 算法工程师', 'FULLTIME', '算法与AI', '深圳', '南山区', '科技生态园9栋A座', 22, 35, 15, 3, '硕士', 1, 5, '1-5年', '["15薪","顶配GPU","弹性办公","股票期权"]',
 '1. 负责复杂版式简历、票据与多栏 PDF 文档的版面分析、表格还原与高精度 OCR 研发；\n2. 优化端到端文档解析准确率与推理吞吐量。',
 '1. 硕士及以上学历，计算机视觉、模式识别、人工智能相关方向；\n2. 精通 Python、PyTorch、OpenCV、Deep Learning 与 OCR 主流框架；\n3. 具备多栏文档布局检测或 VLM 多模态理解经验优先。',
 '["OCR","OpenCV","版面分析","深度学习","硕士优选"]', 'PUBLISHED'),

(18, 3, 2, '跨平台移动开发工程师（Flutter / 小程序）', 'CAMPUS', '移动开发', '广州', '海珠区', '琶洲保利发展广场', 11, 16, 14, 2, '本科', 0, 2, '应届/1-2年', '["14薪","周末双休","餐补","体检"]',
 '1. 负责求职端 App（Flutter）及微信小程序功能研发与体验优化；\n2. 持续改进页面渲染帧率、包体积及网络请求稳定性。',
 '1. 本科及以上学历，熟悉 Flutter(Dart) 或 UniApp/微信小程序开发；\n2. 具备 JavaScript/TypeScript 或 Android/iOS 基础；\n3. 有已上架小程序或 App 作品优先。',
 '["Flutter","微信小程序","UniApp","移动端"]', 'PUBLISHED'),

(19, 1, 2, 'UI/UX设计师（B端与数据大屏）', 'CAMPUS', '设计', '广州', '天河区', '科韵路软件园A座12楼', 9, 14, 13, 2, '本科', 0, 2, '应届/1-2年', '["13薪","周末双休","下午茶","审美自由"]',
 '1. 负责智能招聘平台 Web 端、简历诊断工作台及 ECharts 数据看板的视觉与交互设计；\n2. 沉淀组件规范与设计系统，协同前端精准还原页面效果。',
 '1. 本科及以上学历，视觉传达、工业设计、数字媒体等相关专业优先；\n2. 精通 Figma、Photoshop，熟悉 B 端中后台及数据可视化设计规范；\n3. 投递请附作品集，了解 HTML/CSS 基础者加分。',
 '["UI/UX","Figma","B端设计","数据可视化"]', 'PUBLISHED'),

(20, 5, 4, '软件测试实习生（功能/接口测试）', 'INTERN', '软件测试', '广州', '天河区', '珠江新城高德置地广场', 3, 5, 12, 1, '大专', 0, 1, '在校生/实习', '["大专可投","导师带教","双休","实习证明"]',
 '1. 协助执行 Web 端与移动端功能测试、兼容性测试与接口回归测试；\n2. 准确提交并追踪缺陷单，参与上线前冒烟验证。',
 '1. 大专及以上学历在读，细心严谨，具备良好沟通表达能力；\n2. 熟悉软件测试流程、Postman 接口调试及基础 MySQL 查询；\n3. 了解 Python 或 JMeter 者优先。',
 '["测试实习","Postman","大专友好","广州天河"]', 'PUBLISHED'),

(21, 1, 2, 'Java后端开发工程师（1-3年社招）', 'FULLTIME', '后端开发', '广州', '天河区', '科韵路软件园A座12楼', 16, 24, 14, 2, '本科', 1, 3, '1-3年', '["14薪","五险一金","弹性办公","带薪年假"]',
 '1. 负责招聘匹配核心服务、异步解析流水线和企业端权限体系的设计与持续迭代；\n2. 承担核心接口性能优化、Redis 缓存治理与线上故障快速定位。',
 '1. 本科及以上学历，1-3 年 Java 服务端研发经验；\n2. 精通 Spring Boot、MyBatis-Plus、MySQL、Redis、Spring Security 与 JWT；\n3. 熟悉 RabbitMQ/Kafka、Docker、Linux 与高并发编程；有文档解析（PDFBox/POI）经验优先。',
 '["Java社招","Spring Boot","MySQL调优","Redis","PDFBox"]', 'PUBLISHED'),

(22, 2, 3, '前端架构与可视化工程师（Vue 3 / ECharts）', 'FULLTIME', '前端开发', '深圳', '南山区', '科技生态园9栋B座', 18, 28, 15, 2, '本科', 2, 5, '2-5年', '["15薪","周末双休","年终奖","健身房"]',
 '1. 主导 AI 数据分析平台前端架构、复杂交互工作台与大屏可视化组件体系建设；\n2. 推进前端工程化、自动化测试与 TypeScript 类型安全规范落地。',
 '1. 本科及以上学历，2 年以上前端核心开发经验；\n2. 精通 Vue 3、TypeScript、Vite、Pinia、Element Plus、ECharts；\n3. 熟悉 React、Next.js 或 Playwright 端到端测试者优先。',
 '["资深前端","Vue 3","ECharts","工程化"]', 'PUBLISHED'),

(23, 4, 4, '搜索与推荐算法工程师', 'CAMPUS', '算法与AI', '杭州', '余杭区', '未来科技城EFC', 18, 28, 15, 3, '硕士', 0, 2, '应届/1-2年', '["15薪","算力自由","住房补贴","双休"]',
 '1. 负责岗位推荐召回、多目标精排、语义向量匹配与冷启动策略研发；\n2. 利用用户浏览、收藏、投递、负反馈行为持续优化在线推荐点击率与投递率。',
 '1. 硕士及以上学历（优秀本科生有 Kaggle/CCF 奖项可破格）；\n2. 扎实的机器学习、深度学习、数据结构与算法基础；\n3. 精通 Python、PyTorch、NLP/Embedding、Elasticsearch 或推荐系统全链路经验。',
 '["推荐算法","召回精排","Embedding","冷启动","PyTorch"]', 'PUBLISHED'),

(24, 6, 2, 'C++ / 嵌入式系统开发工程师', 'CAMPUS', '后端开发', '广州', '番禺区', '大学城青蓝街', 13, 19, 13, 2, '本科', 0, 2, '应届/1-2年', '["国企平台","六险二金","周末双休","餐饮补贴"]',
 '1. 负责边缘安全网关与高性能数据包处理引擎的 C/C++ 研发与调优；\n2. 参与 Linux 驱动调试、网络协议栈优化及稳定性测试。',
 '1. 计算机、电子信息、自动化相关专业本科及以上；\n2. 精通 C/C++、Linux 系统编程、多线程并发与计算机网络；\n3. 熟悉操作系统底层原理、Git 与 Shell 脚本者优先。',
 '["C++","Linux","计算机网络","底层研发"]', 'PUBLISHED');

-- 岗位技能要求（明确拆分 REQUIRED 必需 与 PREFERRED 加分）
INSERT INTO `job_skill` (`job_id`, `skill_id`, `raw_name`, `normalized_name`, `requirement_type`, `weight`) VALUES
-- Job 1: Java 校招
(1, 1, 'Java', 'Java', 'REQUIRED', 1.20),
(1, 2, 'Spring Boot', 'Spring Boot', 'REQUIRED', 1.20),
(1, 6, 'MyBatis-Plus', 'MyBatis-Plus', 'REQUIRED', 1.00),
(1, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.20),
(1, 50, 'Redis', 'Redis', 'REQUIRED', 1.10),
(1, 23, 'JWT', 'JWT', 'PREFERRED', 0.80),
(1, 81, 'Docker', 'Docker', 'PREFERRED', 0.80),
(1, 26, 'RabbitMQ', 'RabbitMQ', 'PREFERRED', 0.80),
(1, 7, 'Spring AI', 'Spring AI', 'PREFERRED', 0.90),
-- Job 2: AI 应用开发 (Spring AI)
(2, 1, 'Java', 'Java', 'REQUIRED', 1.10),
(2, 2, 'Spring Boot', 'Spring Boot', 'REQUIRED', 1.20),
(2, 7, 'Spring AI', 'Spring AI', 'REQUIRED', 1.20),
(2, 61, 'LLM', 'LLM', 'REQUIRED', 1.20),
(2, 62, 'RAG', 'RAG', 'REQUIRED', 1.10),
(2, 63, 'Embedding', 'Embedding', 'REQUIRED', 1.10),
(2, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.00),
(2, 50, 'Redis', 'Redis', 'REQUIRED', 1.00),
(2, 65, 'Prompt Engineering', 'Prompt Engineering', 'PREFERRED', 0.90),
(2, 72, 'OCR', 'OCR', 'PREFERRED', 0.90),
-- Job 3: Java 实习
(3, 1, 'Java', 'Java', 'REQUIRED', 1.20),
(3, 2, 'Spring Boot', 'Spring Boot', 'REQUIRED', 1.20),
(3, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.10),
(3, 84, 'Git', 'Git', 'REQUIRED', 0.90),
(3, 50, 'Redis', 'Redis', 'PREFERRED', 0.80),
(3, 32, 'Vue 3', 'Vue 3', 'PREFERRED', 0.80),
(3, 80, 'Linux', 'Linux', 'PREFERRED', 0.70),
-- Job 4: 前端 Vue 3
(4, 32, 'Vue 3', 'Vue 3', 'REQUIRED', 1.30),
(4, 34, 'TypeScript', 'TypeScript', 'REQUIRED', 1.20),
(4, 35, 'JavaScript', 'JavaScript', 'REQUIRED', 1.10),
(4, 38, 'Element Plus', 'Element Plus', 'REQUIRED', 1.00),
(4, 45, 'ECharts', 'ECharts', 'REQUIRED', 1.00),
(4, 41, 'Vite', 'Vite', 'REQUIRED', 0.90),
(4, 43, 'Pinia', 'Pinia', 'PREFERRED', 0.80),
(4, 40, 'Tailwind CSS', 'Tailwind CSS', 'PREFERRED', 0.80),
(4, 16, 'Node.js', 'Node.js', 'PREFERRED', 0.80),
-- Job 5: 大模型算法实习
(5, 8, 'Python', 'Python', 'REQUIRED', 1.20),
(5, 58, 'PyTorch', 'PyTorch', 'REQUIRED', 1.20),
(5, 60, 'NLP', 'NLP', 'REQUIRED', 1.20),
(5, 61, 'LLM', 'LLM', 'REQUIRED', 1.20),
(5, 62, 'RAG', 'RAG', 'REQUIRED', 1.10),
(5, 63, 'Embedding', 'Embedding', 'REQUIRED', 1.10),
(5, 10, 'FastAPI', 'FastAPI', 'PREFERRED', 0.80),
(5, 57, 'Milvus', 'Milvus', 'PREFERRED', 0.80),
-- Job 6: Python AI 工程
(6, 8, 'Python', 'Python', 'REQUIRED', 1.30),
(6, 10, 'FastAPI', 'FastAPI', 'REQUIRED', 1.20),
(6, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.00),
(6, 50, 'Redis', 'Redis', 'REQUIRED', 1.00),
(6, 81, 'Docker', 'Docker', 'REQUIRED', 1.00),
(6, 61, 'LLM', 'LLM', 'PREFERRED', 0.90),
(6, 64, 'LangChain', 'LangChain', 'PREFERRED', 0.90),
(6, 72, 'OCR', 'OCR', 'PREFERRED', 0.80),
-- Job 7: 数据分析
(7, 55, 'SQL', 'SQL', 'REQUIRED', 1.30),
(7, 8, 'Python', 'Python', 'REQUIRED', 1.20),
(7, 69, 'Pandas', 'Pandas', 'REQUIRED', 1.10),
(7, 79, '数据分析', '数据分析', 'REQUIRED', 1.20),
(7, 109, 'Excel', 'Excel', 'REQUIRED', 0.90),
(7, 75, 'Hive', 'Hive', 'PREFERRED', 0.80),
(7, 77, 'Tableau', 'Tableau', 'PREFERRED', 0.80),
(7, 45, 'ECharts', 'ECharts', 'PREFERRED', 0.80),
-- Job 8: Java 高级架构
(8, 1, 'Java', 'Java', 'REQUIRED', 1.30),
(8, 2, 'Spring Boot', 'Spring Boot', 'REQUIRED', 1.20),
(8, 3, 'Spring Cloud', 'Spring Cloud', 'REQUIRED', 1.20),
(8, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.20),
(8, 50, 'Redis', 'Redis', 'REQUIRED', 1.20),
(8, 27, 'Kafka', 'Kafka', 'REQUIRED', 1.10),
(8, 113, '高并发', '高并发', 'REQUIRED', 1.20),
(8, 114, '分布式系统', '分布式系统', 'REQUIRED', 1.20),
(8, 82, 'Kubernetes', 'Kubernetes', 'PREFERRED', 0.90),
-- Job 9: 全栈 (Spring Boot + Vue 3)
(9, 1, 'Java', 'Java', 'REQUIRED', 1.20),
(9, 2, 'Spring Boot', 'Spring Boot', 'REQUIRED', 1.20),
(9, 32, 'Vue 3', 'Vue 3', 'REQUIRED', 1.20),
(9, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.10),
(9, 50, 'Redis', 'Redis', 'REQUIRED', 1.00),
(9, 38, 'Element Plus', 'Element Plus', 'REQUIRED', 1.00),
(9, 81, 'Docker', 'Docker', 'PREFERRED', 0.80),
(9, 83, 'Nginx', 'Nginx', 'PREFERRED', 0.80),
(9, 34, 'TypeScript', 'TypeScript', 'PREFERRED', 0.80),
-- Job 10: 测试开发
(10, 96, '软件测试', '软件测试', 'REQUIRED', 1.20),
(10, 97, '自动化测试', '自动化测试', 'REQUIRED', 1.20),
(10, 8, 'Python', 'Python', 'REQUIRED', 1.10),
(10, 55, 'SQL', 'SQL', 'REQUIRED', 1.00),
(10, 100, 'JMeter', 'JMeter', 'REQUIRED', 1.00),
(10, 102, 'Pytest', 'Pytest', 'PREFERRED', 0.90),
(10, 99, 'Playwright', 'Playwright', 'PREFERRED', 0.90),
(10, 85, 'CI/CD', 'CI/CD', 'PREFERRED', 0.80),
-- Job 11: Go 后端
(11, 12, 'Go', 'Go', 'REQUIRED', 1.30),
(11, 13, 'Gin', 'Gin', 'REQUIRED', 1.10),
(11, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.10),
(11, 50, 'Redis', 'Redis', 'REQUIRED', 1.10),
(11, 110, '数据结构与算法', '数据结构与算法', 'REQUIRED', 1.10),
(11, 27, 'Kafka', 'Kafka', 'PREFERRED', 0.90),
(11, 30, 'gRPC', 'gRPC', 'PREFERRED', 0.90),
(11, 81, 'Docker', 'Docker', 'PREFERRED', 0.80),
-- Job 12: DevOps
(12, 80, 'Linux', 'Linux', 'REQUIRED', 1.30),
(12, 81, 'Docker', 'Docker', 'REQUIRED', 1.30),
(12, 83, 'Nginx', 'Nginx', 'REQUIRED', 1.10),
(12, 87, 'Shell', 'Shell', 'REQUIRED', 1.10),
(12, 85, 'CI/CD', 'CI/CD', 'REQUIRED', 1.00),
(12, 82, 'Kubernetes', 'Kubernetes', 'PREFERRED', 0.90),
(12, 88, 'Prometheus', 'Prometheus', 'PREFERRED', 0.80),
-- Job 13: 前端实习
(13, 35, 'JavaScript', 'JavaScript', 'REQUIRED', 1.20),
(13, 32, 'Vue 3', 'Vue 3', 'REQUIRED', 1.10),
(13, 36, 'HTML5', 'HTML5', 'REQUIRED', 1.00),
(13, 37, 'CSS3', 'CSS3', 'REQUIRED', 1.00),
(13, 44, 'Axios', 'Axios', 'REQUIRED', 0.90),
(13, 34, 'TypeScript', 'TypeScript', 'PREFERRED', 0.90),
(13, 33, 'React', 'React', 'PREFERRED', 0.80),
-- Job 14: AI 产品经理
(14, 104, '产品设计', '产品设计', 'REQUIRED', 1.30),
(14, 105, 'Axure', 'Axure', 'REQUIRED', 1.10),
(14, 79, '数据分析', '数据分析', 'REQUIRED', 1.10),
(14, 61, 'LLM', 'LLM', 'REQUIRED', 1.10),
(14, 106, 'Figma', 'Figma', 'PREFERRED', 0.90),
(14, 55, 'SQL', 'SQL', 'PREFERRED', 0.90),
-- Job 15: 网络安全
(15, 89, '网络安全', '网络安全', 'REQUIRED', 1.30),
(15, 80, 'Linux', 'Linux', 'REQUIRED', 1.20),
(15, 111, '计算机网络', '计算机网络', 'REQUIRED', 1.20),
(15, 8, 'Python', 'Python', 'PREFERRED', 0.90),
-- Job 16: 大数据
(16, 55, 'SQL', 'SQL', 'REQUIRED', 1.20),
(16, 73, 'Spark', 'Spark', 'REQUIRED', 1.20),
(16, 75, 'Hive', 'Hive', 'REQUIRED', 1.20),
(16, 76, 'Flink', 'Flink', 'REQUIRED', 1.10),
(16, 1, 'Java', 'Java', 'REQUIRED', 1.00),
(16, 27, 'Kafka', 'Kafka', 'PREFERRED', 0.90),
(16, 56, 'ClickHouse', 'ClickHouse', 'PREFERRED', 0.80),
-- Job 17: CV/OCR 算法
(17, 8, 'Python', 'Python', 'REQUIRED', 1.20),
(17, 58, 'PyTorch', 'PyTorch', 'REQUIRED', 1.30),
(17, 71, 'OpenCV', 'OpenCV', 'REQUIRED', 1.20),
(17, 72, 'OCR', 'OCR', 'REQUIRED', 1.30),
(17, 67, 'Deep Learning', 'Deep Learning', 'REQUIRED', 1.20),
-- Job 18: 跨平台移动开发
(18, 94, 'Flutter', 'Flutter', 'REQUIRED', 1.20),
(18, 48, '微信小程序', '微信小程序', 'REQUIRED', 1.20),
(18, 35, 'JavaScript', 'JavaScript', 'REQUIRED', 1.00),
(18, 47, 'UniApp', 'UniApp', 'PREFERRED', 0.90),
(18, 90, 'Android', 'Android', 'PREFERRED', 0.80),
-- Job 19: UI/UX
(19, 108, 'UI/UX设计', 'UI/UX设计', 'REQUIRED', 1.30),
(19, 106, 'Figma', 'Figma', 'REQUIRED', 1.20),
(19, 107, 'Photoshop', 'Photoshop', 'REQUIRED', 1.10),
(19, 36, 'HTML5', 'HTML5', 'PREFERRED', 0.70),
-- Job 20: 测试实习
(20, 96, '软件测试', '软件测试', 'REQUIRED', 1.30),
(20, 101, 'Postman', 'Postman', 'REQUIRED', 1.10),
(20, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.00),
(20, 8, 'Python', 'Python', 'PREFERRED', 0.80),
(20, 100, 'JMeter', 'JMeter', 'PREFERRED', 0.80),
-- Job 21: Java 1-3年
(21, 1, 'Java', 'Java', 'REQUIRED', 1.30),
(21, 2, 'Spring Boot', 'Spring Boot', 'REQUIRED', 1.30),
(21, 6, 'MyBatis-Plus', 'MyBatis-Plus', 'REQUIRED', 1.10),
(21, 49, 'MySQL', 'MySQL', 'REQUIRED', 1.20),
(21, 50, 'Redis', 'Redis', 'REQUIRED', 1.20),
(21, 4, 'Spring Security', 'Spring Security', 'REQUIRED', 1.00),
(21, 23, 'JWT', 'JWT', 'REQUIRED', 1.00),
(21, 115, 'PDFBox', 'PDFBox', 'PREFERRED', 0.90),
(21, 116, 'Apache POI', 'Apache POI', 'PREFERRED', 0.90),
(21, 81, 'Docker', 'Docker', 'PREFERRED', 0.90),
-- Job 22: 资深前端
(22, 32, 'Vue 3', 'Vue 3', 'REQUIRED', 1.30),
(22, 34, 'TypeScript', 'TypeScript', 'REQUIRED', 1.30),
(22, 41, 'Vite', 'Vite', 'REQUIRED', 1.10),
(22, 43, 'Pinia', 'Pinia', 'REQUIRED', 1.10),
(22, 38, 'Element Plus', 'Element Plus', 'REQUIRED', 1.10),
(22, 45, 'ECharts', 'ECharts', 'REQUIRED', 1.20),
(22, 33, 'React', 'React', 'PREFERRED', 0.90),
(22, 99, 'Playwright', 'Playwright', 'PREFERRED', 0.90),
-- Job 23: 搜索推荐算法
(23, 8, 'Python', 'Python', 'REQUIRED', 1.20),
(23, 58, 'PyTorch', 'PyTorch', 'REQUIRED', 1.20),
(23, 66, 'Machine Learning', 'Machine Learning', 'REQUIRED', 1.20),
(23, 63, 'Embedding', 'Embedding', 'REQUIRED', 1.20),
(23, 110, '数据结构与算法', '数据结构与算法', 'REQUIRED', 1.20),
(23, 53, 'Elasticsearch', 'Elasticsearch', 'PREFERRED', 0.90),
(23, 60, 'NLP', 'NLP', 'PREFERRED', 0.90),
-- Job 24: C++ 嵌入式
(24, 14, 'C++', 'C++', 'REQUIRED', 1.30),
(24, 15, 'C', 'C', 'REQUIRED', 1.20),
(24, 80, 'Linux', 'Linux', 'REQUIRED', 1.20),
(24, 111, '计算机网络', '计算机网络', 'REQUIRED', 1.10),
(24, 112, '操作系统', '操作系统', 'REQUIRED', 1.10),
(24, 87, 'Shell', 'Shell', 'PREFERRED', 0.80);

-- 示范学生简历（方便 HR 候选人检索与学生端开箱体验）
INSERT INTO `resume` (`id`, `user_id`, `title`, `is_default`, `is_public`, `candidate_name`, `gender`, `age`, `phone`, `email`, `current_city`, `highest_degree_level`, `highest_degree_name`, `graduation_year`, `total_exp_years`, `expected_position`, `expected_city`, `expected_salary_min`, `expected_salary_max`, `job_type`, `self_summary`, `certificates_json`, `semantic_tags_json`, `profile_summary`, `completeness_score`) VALUES
(1, 5, 'Java与AI全栈方向校招简历', 1, 1, '李同学', '男', 22, '13922180001', 'li.student@nfu.edu.cn', '广州', 2, '本科', 2027, 0.5, 'Java后端/AI应用开发工程师', '广州', 10, 16, 'CAMPUS',
 '广州南方学院计算机科学与技术专业应届生，熟悉 Spring Boot、Vue 3、MySQL、Redis 与大模型结构化应用开发，具备从需求分析到全栈部署的完整项目交付能力。',
 '["英语四级(CET-4)","蓝桥杯Java组省二等奖","软件设计师(中级)"]',
 '["Java后端","Spring Boot","AI应用","Vue 3全栈","应届生"]',
 '本科应届生，主攻 Java/Spring Boot 后端与大模型应用落地，具备全栈开发与文档解析项目实践。', 92),

(2, 6, 'Vue 3 前端与数据可视化校招简历', 1, 1, '张雨桐', '女', 22, '13922180002', 'zhang.yt@nfu.edu.cn', '广州', 2, '本科', 2027, 0.5, '前端开发工程师', '广州', 10, 15, 'CAMPUS',
 '专注现代前端工程化与 B 端可视化体验，熟练使用 Vue 3、TypeScript、Element Plus 和 ECharts，有 6 个月互联网前端实习经验。',
 '["英语六级(CET-6)","校级一等奖学金"]',
 '["Vue 3","TypeScript","ECharts","前端工程化"]',
 '本科应届生，6个月前端实习经历，擅长 Vue 3 + TypeScript + ECharts 中后台与可视化研发。', 90),

(3, 7, 'Python与NLP大模型方向简历', 1, 1, '王浩然', '男', 24, '13922180003', 'wang.hr@nfu.edu.cn', '深圳', 3, '硕士', 2027, 1.0, 'AI算法/Python工程师', '深圳', 16, 25, 'CAMPUS',
 '计算机技术硕士在读，研究方向为中文语义检索与文档抽取，熟悉 PyTorch、FastAPI、Embedding 与 RAG 系统评测。',
 '["英语六级(CET-6)","CCF算法竞赛银奖"]',
 '["Python","PyTorch","NLP","RAG","Embedding"]',
 '计算机硕士，具备 1 年 NLP/RAG 科研与实习经验，熟悉 FastAPI 与语义向量检索评测。', 94),

(4, 8, '数据分析与自动化测试简历', 1, 1, '陈思琪', '女', 21, '13922180004', 'chen.sq@nfu.edu.cn', '广州', 2, '本科', 2027, 0.3, '数据分析/测试开发工程师', '广州', 8, 13, 'CAMPUS',
 '信息管理与计算机双修，熟练掌握 SQL、Python(Pandas/Pytest) 及接口性能压测，注重数据驱动与质量保障。',
 '["计算机二级Python","英语四级(CET-4)"]',
 '["数据分析","SQL","Python","自动化测试"]',
 '本科应届生，具备 SQL/Pandas 数据分析及 Pytest/JMeter 测试实践能力。', 85);

INSERT INTO `resume_education` (`resume_id`, `school_name`, `major`, `degree_level`, `degree_name`, `start_date`, `end_date`, `gpa_or_rank`, `description`) VALUES
(1, '广州南方学院', '计算机科学与技术', 2, '本科', '2023-09', '2027-06', 'GPA 3.6/4.0 (前15%)', '主修数据结构与算法、操作系统、计算机网络、数据库原理、Java企业级开发。'),
(2, '广州南方学院', '软件工程', 2, '本科', '2023-09', '2027-06', 'GPA 3.7/4.0 (前10%)', '主修Web前端开发技术、人机交互、软件工程、数据库系统。'),
(3, '华南理工大学', '计算机技术', 3, '硕士', '2024-09', '2027-06', 'GPA 3.8/4.0', '研究方向为自然语言处理、检索增强生成（RAG）与语义匹配。'),
(4, '广州南方学院', '数据科学与大数据技术', 2, '本科', '2023-09', '2027-06', 'GPA 3.5/4.0', '主修概率论与数理统计、Python数据分析、数据库与软件测试技术。');

INSERT INTO `resume_experience` (`resume_id`, `company_name`, `job_title`, `industry`, `start_date`, `end_date`, `is_internship`, `description`) VALUES
(1, '广州智汇云科技有限公司', 'Java后端开发实习生', '互联网/软件服务', '2026-04', '2026-09', 1, '参与企业OA与审批流中台开发，负责基于 Spring Boot + MyBatis-Plus 的 18 个核心 RESTful 接口开发，引入 Redis 缓存将高频查询响应时间从 320ms 降至 45ms。'),
(2, '广州数潮网络科技有限公司', '前端开发实习生', '互联网', '2026-03', '2026-09', 1, '使用 Vue 3 + TypeScript + Element Plus 重构商家数据后台，封装 12 个通用图表与筛选组件，页面首屏加载速度提升 35%。'),
(3, '深圳鹏城智能研究院', 'NLP算法实习生', '人工智能', '2025-11', '2026-08', 1, '负责中文长文档切分与 BGE-M3 向量检索优化，结合混合召回将内部知识库 Top-5 召回率提升 14.2%，并基于 FastAPI 封装推理接口。'),
(4, '广州优测信息科技有限公司', '测试开发实习生', '软件测试', '2026-06', '2026-09', 1, '编写核心交易模块功能与接口用例 240+ 条，基于 Pytest + Postman 搭建回归脚本，并使用 JMeter 完成 500 并发接口压测。');

INSERT INTO `resume_project` (`resume_id`, `project_name`, `role_name`, `tech_stack`, `start_date`, `end_date`, `description`, `achievements`) VALUES
(1, '基于Spring Boot与AI的智能简历分析与岗位推荐系统', '核心开发者', 'Spring Boot, Spring AI, DeepSeek, Ollama bge-m3, MySQL, Redis, Vue 3, PDFBox, Tesseract OCR', '2026-10', '2026-12',
 '设计并实现面向毕业生与企业HR的智能招聘匹配系统，涵盖异步多格式简历解析、敏感信息脱敏、技能归一化、Embedding+六维规则混合推荐与AI可解释分析。',
 '实现 PDF/Word/扫描件混合解析与 JSON Schema 强校验，通过 Redis 哈希缓存降低大模型重复调用 60%+。'),
(2, '企业级多维运营数据大屏与低代码配置台', '前端主程', 'Vue 3, TypeScript, Vite, Pinia, Element Plus, ECharts, Axios', '2026-04', '2026-08',
 '基于 Vue 3 + ECharts 开发支持拖拽布局与实时刷新的数据监控大屏，支持漏斗、雷达图与趋势分析。',
 '支撑日均 5000+ 运营访问，封装可复用图表 Hook 减少重复代码 40%。'),
(3, '中文领域知识库多路检索与重排评测框架', '项目负责人', 'Python, PyTorch, FastAPI, BGE-M3, RAG, Milvus, Docker', '2025-12', '2026-06',
 '构建基于 BM25 与 BGE-M3 稠密向量的双路召回与交叉编码重排系统，并内置 NDCG@K/MRR 自动评测管道。',
 '在自建 3000 篇中文技术文档测试集上 NDCG@10 达到 0.84。'),
(4, '电商用户留存与转化漏斗分析平台', '数据分析与测试', 'Python, Pandas, SQL, MySQL, ECharts, Pytest', '2026-03', '2026-06',
 '基于 MySQL 百万级脱敏订单日志完成 RFM 客户分层与转化漏斗分析，并编写自动化数据一致性校验脚本。',
 '定位 2 处核心流失环节，形成完整可视化分析报告。');

INSERT INTO `resume_skill` (`resume_id`, `skill_id`, `raw_name`, `normalized_name`, `category`, `proficiency`, `weight`) VALUES
-- Resume 1
(1, 1, 'Java', 'Java', 'BACKEND', '熟练', 1.20),
(1, 2, 'Spring Boot', 'Spring Boot', 'BACKEND', '熟练', 1.20),
(1, 6, 'MyBatis-Plus', 'MyBatis-Plus', 'BACKEND', '熟练', 1.10),
(1, 49, 'MySQL', 'MySQL', 'DATABASE', '熟练', 1.15),
(1, 50, 'Redis', 'Redis', 'DATABASE', '熟悉', 1.10),
(1, 32, 'Vue 3', 'Vue 3', 'FRONTEND', '熟悉', 1.00),
(1, 38, 'Element Plus', 'Element Plus', 'FRONTEND', '熟悉', 0.95),
(1, 7, 'Spring AI', 'Spring AI', 'AI_DATA', '熟悉', 1.10),
(1, 61, 'DeepSeek LLM', 'LLM', 'AI_DATA', '熟悉', 1.10),
(1, 63, 'Embedding', 'Embedding', 'AI_DATA', '熟悉', 1.05),
(1, 115, 'PDFBox', 'PDFBox', 'BACKEND', '熟悉', 0.95),
(1, 72, 'Tesseract OCR', 'OCR', 'AI_DATA', '熟悉', 0.95),
(1, 23, 'JWT', 'JWT', 'BACKEND', '熟练', 1.00),
(1, 84, 'Git', 'Git', 'DEVOPS', '熟练', 0.95),
-- Resume 2
(2, 32, 'Vue 3', 'Vue 3', 'FRONTEND', '精通', 1.25),
(2, 34, 'TypeScript', 'TypeScript', 'FRONTEND', '熟练', 1.20),
(2, 35, 'JavaScript', 'JavaScript', 'FRONTEND', '精通', 1.20),
(2, 38, 'Element Plus', 'Element Plus', 'FRONTEND', '熟练', 1.10),
(2, 45, 'ECharts', 'ECharts', 'FRONTEND', '熟练', 1.15),
(2, 41, 'Vite', 'Vite', 'FRONTEND', '熟练', 1.05),
(2, 43, 'Pinia', 'Pinia', 'FRONTEND', '熟练', 1.05),
(2, 36, 'HTML5', 'HTML5', 'FRONTEND', '熟练', 1.00),
(2, 37, 'CSS3', 'CSS3', 'FRONTEND', '熟练', 1.00),
(2, 44, 'Axios', 'Axios', 'FRONTEND', '熟练', 1.00),
-- Resume 3
(3, 8, 'Python', 'Python', 'BACKEND', '精通', 1.25),
(3, 58, 'PyTorch', 'PyTorch', 'AI_DATA', '熟练', 1.20),
(3, 60, 'NLP', 'NLP', 'AI_DATA', '熟练', 1.20),
(3, 61, 'LLM', 'LLM', 'AI_DATA', '熟练', 1.20),
(3, 62, 'RAG', 'RAG', 'AI_DATA', '熟练', 1.20),
(3, 63, 'Embedding', 'Embedding', 'AI_DATA', '精通', 1.20),
(3, 10, 'FastAPI', 'FastAPI', 'BACKEND', '熟练', 1.10),
(3, 57, 'Milvus', 'Milvus', 'DATABASE', '熟悉', 1.00),
(3, 81, 'Docker', 'Docker', 'DEVOPS', '熟悉', 1.00),
(3, 110, '数据结构与算法', '数据结构与算法', 'GENERAL', '熟练', 1.15),
-- Resume 4
(4, 55, 'SQL', 'SQL', 'DATABASE', '熟练', 1.20),
(4, 8, 'Python', 'Python', 'BACKEND', '熟练', 1.15),
(4, 69, 'Pandas', 'Pandas', 'AI_DATA', '熟练', 1.10),
(4, 79, '数据分析', '数据分析', 'AI_DATA', '熟练', 1.15),
(4, 96, '软件测试', '软件测试', 'TESTING', '熟练', 1.15),
(4, 102, 'Pytest', 'Pytest', 'TESTING', '熟悉', 1.05),
(4, 100, 'JMeter', 'JMeter', 'TESTING', '熟悉', 1.05),
(4, 101, 'Postman', 'Postman', 'TESTING', '熟练', 1.00),
(4, 49, 'MySQL', 'MySQL', 'DATABASE', '熟练', 1.10);
