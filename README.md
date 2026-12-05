# 基于 Spring Boot 与 AI 的智能简历分析与岗位推荐系统

> **课题名称**：基于 Spring Boot 与 AI 的智能简历分析与岗位推荐系统设计与实现  
> **设计文档**：详见 [docs/设计计划.md](docs/设计计划.md)

## 核心功能主线

1. **简历解析**：PDF / DOCX / 图片上传，PDFBox / Apache POI + Tesseract OCR（`chi_sim+eng`），本地敏感信息脱敏 + Spring AI 调用 DeepSeek 结构化抽取 + 左右分栏人工校对。
2. **人才画像构建**：标准技能词典与同义词归一化、多维信息整合、ECharts 能力与技能可视化、Redis 缓存复用。
3. **岗位匹配推荐**：Ollama `bge-m3` 语义向量化余弦相似度 + 六维可配置规则加权评分 + 软硬约束降权 + AI 故障降级。
4. **匹配原因分析**：列表页秒级规则解释（总分/六维雷达/命中与缺失技能），详情页按需 DeepSeek 深度分析并缓存。
5. **简历完善建议**：面向选定目标岗位 JD 的缺失技能分析 + 项目经历 STAR 法则改写对比建议。
6. **HR 候选人检索与排序**：按目标岗位匹配度智能排序 + 多条件人才库检索 + 投递初筛匹配摘要。

## 目录结构

```text
C:\Users\22187\Desktop\bishe\
├── reverse_analysis/     # 智联/前程无忧逆向分析参考素材
├── backend/              # Spring Boot 3 (JDK 21) + Spring AI + MyBatis-Plus
├── frontend/             # Vue 3 + Vite + Element Plus + Pinia + ECharts
├── sql/                  # 建表 DDL、标准技能词典、脱敏演示数据
├── eval/                 # 推荐算法对照实验与评估报告
└── docs/                 # 设计计划、数据库文档与接口契约
```
