package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.dto.ResumeAdviceVO;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates target-job-oriented Resume Optimization Advice:
 * - Missing core skills & high-frequency JD keyword checklist
 * - Skill gap analysis
 * - Anti-hallucination STAR-method project rewrite Diff cards (never fabricates experiences)
 * - Persistent history in MySQL (reused when resume_hash & job_hash are unchanged)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeAdviceService {
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ResumeAdviceMapper adviceMapper;
    private final ResumeMapper resumeMapper;
    private final JobMapper jobMapper;
    private final CompanyMapper companyMapper;
    private final MatchEngineService matchEngineService;
    private final AdminService adminService;
    private final AiGatewayService aiGatewayService;

    @Data
    private static class LlmAdvicePayload {
        private List<ResumeAdviceVO.MissingKeywordItem> missingKeywords = new ArrayList<>();
        private String skillGapAnalysis;
        private List<ResumeAdviceVO.StarRewriteItem> starRewrites = new ArrayList<>();
        private String overallAdvice;
    }

    public ResumeAdviceVO generateAdvice(Long resumeId, Long jobId, boolean forceRefresh, CurrentUser currentUser) {
        Resume resume = resumeMapper.selectById(resumeId);
        if (resume == null) throw new BusinessException(404, "简历不存在");
        if (!"ADMIN".equals(currentUser.getRole()) && !Objects.equals(resume.getUserId(), currentUser.getUserId())) {
            throw new BusinessException(403, "仅简历本人可生成简历优化建议");
        }

        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "目标岗位不存在");

        // Ensure fresh match assessment & content hashes
        MatchItemVO match = matchEngineService.evaluateSinglePair(resumeId, jobId, currentUser);
        resume = resumeMapper.selectById(resumeId);
        job = jobMapper.selectById(jobId);

        boolean mockFailure = adminService.isMockAiFailure();
        ResumeAdvice existing = adviceMapper.selectOne(new LambdaQueryWrapper<ResumeAdvice>()
                .eq(ResumeAdvice::getResumeId, resumeId)
                .eq(ResumeAdvice::getJobId, jobId));

        boolean validCache = !forceRefresh
                && !mockFailure
                && existing != null
                && Objects.equals(existing.getResumeHash(), resume.getContentHash())
                && Objects.equals(existing.getJobHash(), job.getContentHash())
                && (existing.getDegraded() == null || existing.getDegraded() == 0);

        if (validCache) {
            ResumeAdviceVO vo = toVO(existing, job, companyMapper.selectById(job.getCompanyId()), match);
            vo.setCacheHit(true);
            return vo;
        }

        MatchEngineService.ResumeBundle bundle = matchEngineService.loadResumeBundle(resume);
        String prompt = buildAdvicePrompt(bundle, job, match);
        AiGatewayService.ChatCallResult llm = aiGatewayService.callTextLlm(prompt);

        LlmAdvicePayload payload = null;
        String modelUsed = llm.getModelUsed();
        boolean degraded = llm.isDegraded();

        if (llm.getText() != null && !llm.getText().isBlank()) {
            String json = aiGatewayService.extractJsonObject(llm.getText());
            payload = JsonUtil.fromJson(json, LlmAdvicePayload.class);
        }

        if (payload == null || (payload.getStarRewrites().isEmpty() && payload.getMissingKeywords().isEmpty()
                && (payload.getOverallAdvice() == null || payload.getOverallAdvice().isBlank()))) {
            payload = buildRuleFallbackAdvice(bundle, job, match, llm.isMockFailure());
            modelUsed = llm.isMockFailure() ? "RULE_FALLBACK(MOCK_FAILURE)" : "RULE_FALLBACK";
            degraded = true;
        } else {
            // Ensure missing required skills are always surfaced in missingKeywords
            enrichMissingKeywordsIfNeeded(payload, match);
        }

        ResumeAdvice entity = existing != null ? existing : new ResumeAdvice();
        entity.setResumeId(resumeId);
        entity.setJobId(jobId);
        entity.setResumeHash(nullToEmpty(resume.getContentHash()));
        entity.setJobHash(nullToEmpty(job.getContentHash()));
        entity.setMissingKeywordsJson(JsonUtil.toJson(payload.getMissingKeywords()));
        entity.setSkillGapAnalysis(nullToEmpty(payload.getSkillGapAnalysis()));
        entity.setStarRewritesJson(JsonUtil.toJson(payload.getStarRewrites()));
        entity.setOverallAdvice(nullToEmpty(payload.getOverallAdvice()));
        entity.setAiModel(modelUsed);
        entity.setDegraded(degraded ? 1 : 0);

        if (entity.getId() == null) {
            adviceMapper.insert(entity);
        } else {
            adviceMapper.updateById(entity);
        }

        ResumeAdvice saved = adviceMapper.selectById(entity.getId());
        ResumeAdviceVO vo = toVO(saved != null ? saved : entity, job, companyMapper.selectById(job.getCompanyId()), match);
        vo.setCacheHit(false);
        return vo;
    }

    public List<ResumeAdviceVO> listHistory(Long resumeId, CurrentUser currentUser) {
        List<Long> targetResumeIds;
        if (resumeId != null) {
            Resume r = resumeMapper.selectById(resumeId);
            if (r == null) throw new BusinessException(404, "简历不存在");
            if (!"ADMIN".equals(currentUser.getRole()) && !Objects.equals(r.getUserId(), currentUser.getUserId())) {
                throw new BusinessException(403, "无权查看他人优化建议历史");
            }
            targetResumeIds = List.of(resumeId);
        } else {
            targetResumeIds = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                            .eq(Resume::getUserId, currentUser.getUserId()))
                    .stream().map(Resume::getId).toList();
            if (targetResumeIds.isEmpty()) return Collections.emptyList();
        }

        List<ResumeAdvice> list = adviceMapper.selectList(new LambdaQueryWrapper<ResumeAdvice>()
                .in(ResumeAdvice::getResumeId, targetResumeIds)
                .orderByDesc(ResumeAdvice::getUpdatedAt));
        if (list.isEmpty()) return Collections.emptyList();

        Set<Long> jobIds = list.stream().map(ResumeAdvice::getJobId).collect(Collectors.toSet());
        Map<Long, Job> jobMap = jobMapper.selectBatchIds(jobIds).stream()
                .collect(Collectors.toMap(Job::getId, j -> j));
        Set<Long> companyIds = jobMap.values().stream().map(Job::getCompanyId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Company> companyMap = companyIds.isEmpty() ? Map.of() :
                companyMapper.selectBatchIds(companyIds).stream().collect(Collectors.toMap(Company::getId, c -> c));

        List<ResumeAdviceVO> out = new ArrayList<>();
        for (ResumeAdvice ra : list) {
            Job j = jobMap.get(ra.getJobId());
            Company c = j == null ? null : companyMap.get(j.getCompanyId());
            ResumeAdviceVO vo = toVO(ra, j, c, null);
            vo.setCacheHit(true);
            out.add(vo);
        }
        return out;
    }

    private String buildAdvicePrompt(MatchEngineService.ResumeBundle bundle, Job job, MatchItemVO match) {
        Resume r = bundle.getResume();
        String projectsJson = bundle.getProjects().stream()
                .map(p -> String.format("- 项目名：%s | 角色：%s | 技术栈：%s | 描述：%s | 成果：%s",
                        nullToEmpty(p.getProjectName()), nullToEmpty(p.getRoleName()),
                        nullToEmpty(p.getTechStack()), nullToEmpty(p.getDescription()), nullToEmpty(p.getAchievements())))
                .collect(Collectors.joining("\n"));
        String expJson = bundle.getExperiences().stream()
                .map(e -> String.format("- 公司/岗位：%s - %s | 描述：%s",
                        nullToEmpty(e.getCompanyName()), nullToEmpty(e.getJobTitle()), nullToEmpty(e.getDescription())))
                .collect(Collectors.joining("\n"));

        return String.format("""
                你是严谨的高校就业指导与简历润色专家。请对照目标岗位 JD 和候选人真实简历，输出面向该目标岗位的简历完善建议，严格只输出合法 JSON 对象，禁止输出 Markdown 代码块标记或额外文字。

                【严格防幻觉与学术诚信铁律】
                1. 严禁为候选人编造任何未做过的项目、未就职过的公司、未掌握的技能或虚假业绩数字！
                2. STAR 改写必须完全基于候选人现有的真实项目或实习经历：如果原文缺少量化指标（如 QPS、耗时降低比例、用户数），请用显式占位符提示学生自行补充，例如“[请补充真实量化数据，如接口响应耗时降低XX%%]”，并在 placeholdersToFill 数组中列出待补充项。
                3. missingKeywords 列出目标岗位要求但简历缺失或表达不足的核心技能与高频关键词（3~8项），按 priority 分为 HIGH（必需技能/强要求）与 MEDIUM（加分项/业务关键词）。
                4. starRewrites 针对简历中的真实项目（如无项目则针对实习经历）输出 1~3 条 STAR 法则改写前后对比卡片。

                严格遵守以下 JSON Schema：
                {
                  "missingKeywords": [
                    {
                      "keyword": "Docker",
                      "priority": "HIGH",
                      "reason": "JD 明确要求容器化部署能力，当前简历未体现",
                      "suggestedSection": "专业技能 / 项目经历"
                    }
                  ],
                  "skillGapAnalysis": "120~200字客观技能与经历差距诊断",
                  "starRewrites": [
                    {
                      "projectName": "原项目名称",
                      "originalText": "原简历中的项目描述与成果原文",
                      "rewrittenText": "按 STAR 法则润色后的专业表述（缺失量化数据时使用[请补充...]占位符）",
                      "situation": "背景(S)",
                      "task": "目标任务(T)",
                      "action": "核心技术行动(A)",
                      "result": "量化成果(R)",
                      "placeholdersToFill": ["请补充实测平均响应耗时或并发量"],
                      "improvementPoints": ["突出与JD对齐的核心技术关键词", "采用动宾结构与STAR因果逻辑"]
                    }
                  ],
                  "overallAdvice": "120~200字整体投递与简历结构优化建议"
                }

                === 当前六维匹配诊断 ===
                综合分：%.1f | 技能分：%.1f | 经历分：%.1f
                命中技能：%s
                缺失必需技能：%s
                缺失加分技能：%s
                约束提示：%s

                === 候选人真实简历 ===
                意向岗位：%s | 学历：%s | 经验：%.1f年
                已有技能：%s
                真实项目经历：
                %s
                真实实习/工作经历：
                %s

                === 目标岗位 JD ===
                岗位：%s（%s，%s，%d-%dK）
                岗位职责：%s
                任职要求：%s
                """,
                match.getTotalScore(), match.getSkillScore(), match.getExperienceScore(),
                String.join("、", match.getMatchedSkills()),
                String.join("、", match.getMissingRequiredSkills()),
                String.join("、", match.getMissingPreferredSkills()),
                match.getConstraintWarnings().isEmpty() ? "无" : String.join("；", match.getConstraintWarnings()),
                nullToEmpty(r.getExpectedPosition()), nullToEmpty(r.getHighestDegreeName()),
                r.getTotalExpYears() == null ? 0.0 : r.getTotalExpYears().doubleValue(),
                bundle.getSkills().stream().map(s -> s.getNormalizedName() + "(" + s.getProficiency() + ")").collect(Collectors.joining("、")),
                projectsJson.isEmpty() ? "暂无项目经历" : projectsJson,
                expJson.isEmpty() ? "暂无实习/工作经历" : expJson,
                nullToEmpty(job.getTitle()), nullToEmpty(job.getCategory()), nullToEmpty(job.getCity()),
                job.getSalaryMin(), job.getSalaryMax(),
                nullToEmpty(job.getDescription()), nullToEmpty(job.getRequirements())
        );
    }

    private LlmAdvicePayload buildRuleFallbackAdvice(
            MatchEngineService.ResumeBundle bundle,
            Job job,
            MatchItemVO match,
            boolean mockFailure) {
        LlmAdvicePayload p = new LlmAdvicePayload();

        for (String miss : match.getMissingRequiredSkills()) {
            ResumeAdviceVO.MissingKeywordItem item = new ResumeAdviceVO.MissingKeywordItem();
            item.setKeyword(miss);
            item.setPriority("HIGH");
            item.setReason("该技能为【" + job.getTitle() + "】的核心必需技能，建议结合自身真实学习或项目经历补齐表达");
            item.setSuggestedSection("专业技能 / 项目经历");
            p.getMissingKeywords().add(item);
        }
        for (String miss : match.getMissingPreferredSkills()) {
            ResumeAdviceVO.MissingKeywordItem item = new ResumeAdviceVO.MissingKeywordItem();
            item.setKeyword(miss);
            item.setPriority("MEDIUM");
            item.setReason("该技能为目标岗位加分项，若已有了解或实践经验建议在简历中显式标出");
            item.setSuggestedSection("专业技能 / 个人亮点");
            p.getMissingKeywords().add(item);
        }

        String prefix = mockFailure
                ? "【降级模式提示：当前开启了 AI 故障降级开关，以下为规则与 STAR 模板引擎生成的保底优化建议】"
                : "【降级模式提示：大模型服务暂不可用，以下为本地规则引擎生成的优化建议】";

        p.setSkillGapAnalysis(prefix + String.format(
                "当前简历与【%s】综合匹配 %.1f 分（技能匹配 %.1f 分）。已命中 %d 项岗位技能（%s），缺失 %d 项必需技能（%s）。建议优先在简历顶部“专业技能”和核心项目中突出已掌握的高匹配技术词，并对缺失项开展针对性查漏补缺（切勿虚构未掌握技术）。",
                job.getTitle(), match.getTotalScore(), match.getSkillScore(),
                match.getMatchedSkills().size(),
                match.getMatchedSkills().isEmpty() ? "无" : String.join("、", match.getMatchedSkills().stream().limit(5).toList()),
                match.getMissingRequiredSkills().size(),
                match.getMissingRequiredSkills().isEmpty() ? "无" : String.join("、", match.getMissingRequiredSkills())
        ));

        // Build deterministic STAR rewrite suggestions for existing projects
        List<ResumeProject> projects = bundle.getProjects();
        if (!projects.isEmpty()) {
            for (ResumeProject proj : projects.stream().limit(2).toList()) {
                ResumeAdviceVO.StarRewriteItem rw = new ResumeAdviceVO.StarRewriteItem();
                rw.setProjectName(proj.getProjectName());
                String orig = nullToEmpty(proj.getDescription())
                        + (proj.getAchievements() != null && !proj.getAchievements().isBlank() ? "\n成果：" + proj.getAchievements() : "");
                rw.setOriginalText(orig);
                String role = nullToEmpty(proj.getRoleName()).isEmpty() ? "核心开发成员" : proj.getRoleName();
                String stack = nullToEmpty(proj.getTechStack());
                rw.setSituation("围绕「" + proj.getProjectName() + "」实际业务场景，针对系统性能、自动化程度或协作效率痛点开展研发。");
                rw.setTask("担任" + role + "，负责核心模块架构设计与前后端/数据链路落地。");
                rw.setAction("基于 " + (stack.isEmpty() ? "项目核心技术栈" : stack) + " 完成核心功能实现与稳定性优化：" + nullToEmpty(proj.getDescription()));
                rw.setResult(proj.getAchievements() != null && !proj.getAchievements().isBlank()
                        ? proj.getAchievements() + "（建议补充：[请补充真实并发量/耗时变化/代码覆盖率等可验证指标]）"
                        : "[请补充真实量化成果，如接口平均响应时间降低XX%、处理数据规模达XX条或上线稳定运行XX天]");
                rw.setRewrittenText(String.format("【背景与职责】在「%s」中担任%s，针对核心业务需求负责模块设计与交付；\n【技术方案】采用 %s 实现关键流程，%s\n【量化成果】%s",
                        proj.getProjectName(), role, stack.isEmpty() ? "主流工程技术栈" : stack,
                        nullToEmpty(proj.getDescription()), rw.getResult()));
                rw.setPlaceholdersToFill(List.of(
                        "请核实并补充具体业务规模（如数据量/接口数/日活）",
                        "请补充可量化的性能或效率提升指标（切勿凭空估算）"
                ));
                rw.setImprovementPoints(List.of(
                        "拆分为 S-T-A-R 四段式因果结构，便于 HR 在 10 秒内抓住亮点",
                        "前置核心技术栈关键词，提高与目标岗位 JD 的检索重合度",
                        "对缺少指标之处保留显式占位符，杜绝虚假编造"
                ));
                p.getStarRewrites().add(rw);
            }
        } else if (!bundle.getExperiences().isEmpty()) {
            ResumeExperience ex = bundle.getExperiences().get(0);
            ResumeAdviceVO.StarRewriteItem rw = new ResumeAdviceVO.StarRewriteItem();
            rw.setProjectName(ex.getCompanyName() + " · " + ex.getJobTitle());
            rw.setOriginalText(nullToEmpty(ex.getDescription()));
            rw.setSituation("在" + ex.getCompanyName() + "担任" + ex.getJobTitle() + "期间，参与核心团队业务研发。");
            rw.setTask("按迭代周期高质量交付所负责模块并与团队协作上线。");
            rw.setAction(nullToEmpty(ex.getDescription()));
            rw.setResult("[请补充该段经历的真实量化产出，如交付接口数量、性能提升比例或缺陷率下降数据]");
            rw.setRewrittenText("【背景】" + rw.getSituation() + "\n【行动】" + rw.getAction() + "\n【成果】" + rw.getResult());
            rw.setPlaceholdersToFill(List.of("请补充该段实习/工作经历的真实量化产出指标"));
            rw.setImprovementPoints(List.of("采用 STAR 结构重排叙述顺序", "补充结果导向指标占位符"));
            p.getStarRewrites().add(rw);
        }

        p.setOverallAdvice("1. 将与【" + job.getTitle() + "】高度契合的核心技能置顶到“专业技能”首行，并标注熟练度；\n"
                + "2. 按 STAR 法则逐条打磨 1~2 个最相关项目，确保每条经历包含「技术选型原因 + 个人核心贡献 + 可验证量化成果」；\n"
                + "3. 针对缺失的必需技能，可在投递前快速补齐原理与小型 Demo，面试时诚实说明掌握程度与迁移学习能力。");
        return p;
    }

    private void enrichMissingKeywordsIfNeeded(LlmAdvicePayload payload, MatchItemVO match) {
        Set<String> existing = payload.getMissingKeywords().stream()
                .map(k -> k.getKeyword() == null ? "" : k.getKeyword().trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        for (String miss : match.getMissingRequiredSkills()) {
            if (!existing.contains(miss.trim().toLowerCase(Locale.ROOT))) {
                ResumeAdviceVO.MissingKeywordItem item = new ResumeAdviceVO.MissingKeywordItem();
                item.setKeyword(miss);
                item.setPriority("HIGH");
                item.setReason("目标岗位必需技能缺口（后端技能词典比对检出）");
                item.setSuggestedSection("专业技能 / 项目经历");
                payload.getMissingKeywords().add(0, item);
            }
        }
    }

    private ResumeAdviceVO toVO(ResumeAdvice entity, Job job, Company company, MatchItemVO match) {
        ResumeAdviceVO vo = new ResumeAdviceVO();
        vo.setId(entity.getId());
        vo.setResumeId(entity.getResumeId());
        vo.setJobId(entity.getJobId());
        if (job != null) {
            vo.setJobTitle(job.getTitle());
            vo.setJobCity(job.getCity());
            vo.setSalaryRange(job.getSalaryMin() + "-" + job.getSalaryMax() + "K");
        }
        if (company != null) {
            vo.setCompanyName(company.getName());
        }
        vo.setMatchSummary(match);

        List<ResumeAdviceVO.MissingKeywordItem> kws = JsonUtil.fromJson(
                entity.getMissingKeywordsJson(), new TypeReference<>() {});
        vo.setMissingKeywords(kws == null ? new ArrayList<>() : kws);

        List<ResumeAdviceVO.StarRewriteItem> rws = JsonUtil.fromJson(
                entity.getStarRewritesJson(), new TypeReference<>() {});
        vo.setStarRewrites(rws == null ? new ArrayList<>() : rws);

        vo.setSkillGapAnalysis(entity.getSkillGapAnalysis());
        vo.setOverallAdvice(entity.getOverallAdvice());
        vo.setAiModel(entity.getAiModel());
        vo.setDegraded(entity.getDegraded() != null && entity.getDegraded() == 1);
        vo.setUpdatedAt(entity.getUpdatedAt() != null ? entity.getUpdatedAt().format(DT_FMT) : "");
        return vo;
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
