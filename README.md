# 基于 Spring Boot 与 AI 的智能简历分析与岗位推荐系统（智聘 AI）

> **课题名称**：基于 Spring Boot 与 AI 的智能简历分析与岗位推荐系统设计与实现  
> **在线演示与代码展示手册**：[答辩在线演示与代码展示手册.md](答辩在线演示与代码展示手册.md)  
> **启动与云端部署说明**：[docs/启动与演示说明.md](docs/启动与演示说明.md)

## 核心功能主线

1. **多格式简历异步解析与脱敏**：PDF / DOCX（含页眉页脚/嵌套表格/文本框）/ 图片上传，文件魔数与防图片解压炸弹校验，PDFBox / Apache POI + Tesseract OCR（`chi_sim+eng`，30s 超时保护），本地手机号/邮箱/身份证/微信/QQ 脱敏 + Spring AI 调用 DeepSeek 结构化抽取 + 左右分栏人工校对（Blob Bearer 安全预览）。
2. **多维人才画像构建**：240+ 全行业标准技能词典原子快照与同义词归一化、简历完整 CRUD 闭环、ECharts 能力与技能可视化、Redis 缓存复用。
3. **四阶段六维混合岗位推荐**：Ollama `bge-m3` 语义向量化余弦相似度 + 六维可配置加权评分 + 词边界经历相关性 + 软硬约束降权 + Redis O(1) 版本号缓存失效 + 三级 AI 故障降级网关。
4. **可解释匹配分析与防幻觉 STAR 建议**：列表页秒级规则解释与六维雷达图，详情页按需 DeepSeek 防幻觉深度分析；面向任意目标岗位 JD 的缺失技能分析与 STAR 改写对比（支持一键回写简历项目）。
5. **HR 招聘闭环与平台运维治理**：JD 一键 AI 解析、岗位审批与投递状态机防越权、候选人批量无 N+1 排序与人才库检索、JWT 实时吊销、管理员 ECharts 数据看板、四策略算法对照评测与全行业公开源实时同步。

## 目录结构

```text
C:\Users\22187\Desktop\bishe\
├── backend/              # Spring Boot 3.4.3 (JDK 21) + Spring AI 1.0 + MyBatis-Plus + Redis 8
├── frontend/             # Vue 3.5 + Vite 6（按需打包）+ Element Plus + Pinia + 模块化 ECharts
├── sql/                  # 建表 DDL、240+ 标准技能词典、全行业与演示数据
├── eval/                 # 四策略算法对照实验脚本、评测指标与报告
├── tests/                # 57 项全栈自动化回归测试（JUnit 5 + Pytest + Playwright）
└── docs/                 # 启动部署说明、测试清单、多格式测试简历与论文图表
```
