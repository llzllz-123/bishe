package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.JobCategory;
import com.bishe.resume.mapper.JobCategoryMapper;
import com.bishe.resume.mapper.JobMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Full-Industry Two-Level Job Taxonomy Service (15 Major Groups x 85 Sub-Categories).
 */
@Service
@RequiredArgsConstructor
public class JobCategoryService {
    private final JobCategoryMapper categoryMapper;
    private final JobMapper jobMapper;

    public Map<String, Object> getCategoryTreeWithCounts() {
        List<JobCategory> all = categoryMapper.selectList(
                new LambdaQueryWrapper<JobCategory>().orderByAsc(JobCategory::getSortOrder));
        List<Job> published = jobMapper.selectList(
                new LambdaQueryWrapper<Job>()
                        .select(Job::getId, Job::getCategoryGroup, Job::getCategory, Job::getSourcePlatform)
                        .eq(Job::getStatus, "PUBLISHED"));

        Map<String, Long> groupCounts = new HashMap<>();
        Map<String, Long> subCounts = new HashMap<>();
        Map<String, Long> sourceCounts = new LinkedHashMap<>();

        for (Job j : published) {
            String g = j.getCategoryGroup() == null || j.getCategoryGroup().isBlank() ? "互联网与IT技术" : j.getCategoryGroup();
            String c = j.getCategory() == null ? "" : j.getCategory();
            String src = j.getSourcePlatform() == null || j.getSourcePlatform().isBlank() ? "LOCAL" : j.getSourcePlatform();
            groupCounts.merge(g, 1L, Long::sum);
            subCounts.merge(g + "::" + c, 1L, Long::sum);
            sourceCounts.merge(src, 1L, Long::sum);
        }

        List<JobCategory> groups = all.stream().filter(c -> c.getLevel() != null && c.getLevel() == 1).toList();
        Map<Long, List<JobCategory>> childrenByParent = all.stream()
                .filter(c -> c.getLevel() != null && c.getLevel() == 2)
                .collect(Collectors.groupingBy(JobCategory::getParentId));

        List<Map<String, Object>> tree = new ArrayList<>();
        for (JobCategory g : groups) {
            Map<String, Object> gNode = new LinkedHashMap<>();
            gNode.put("id", g.getId());
            gNode.put("code", g.getCode());
            gNode.put("name", g.getName());
            gNode.put("searchKeywords", g.getSearchKeywords());
            gNode.put("jobCount", groupCounts.getOrDefault(g.getName(), 0L));

            List<Map<String, Object>> childList = new ArrayList<>();
            for (JobCategory child : childrenByParent.getOrDefault(g.getId(), Collections.emptyList())) {
                Map<String, Object> cNode = new LinkedHashMap<>();
                cNode.put("id", child.getId());
                cNode.put("code", child.getCode());
                cNode.put("name", child.getName());
                cNode.put("parentName", g.getName());
                cNode.put("searchKeywords", child.getSearchKeywords());
                cNode.put("jobCount", subCounts.getOrDefault(g.getName() + "::" + child.getName(), 0L));
                childList.add(cNode);
            }
            gNode.put("children", childList);
            tree.add(gNode);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("totalPublishedJobs", published.size());
        resp.put("groupCount", groups.size());
        resp.put("subCategoryCount", all.size() - groups.size());
        resp.put("sourceCounts", sourceCounts);
        resp.put("tree", tree);
        return resp;
    }

    /**
     * Resolves an exact valid [categoryGroup, category] pair from hints and free text.
     */
    public String[] resolveCategoryPair(String groupHint, String categoryHint, String text) {
        return resolveCategoryPairWithTitle(groupHint, categoryHint, "", text);
    }

    /**
     * Title-weighted category resolver: job title & explicit categoryHint carry 4x weight over body text,
     * and ASCII terms use strict word boundaries to avoid false positives (e.g. "their"->hr, "maintain"->ai, "require"->ui).
     */
    public String[] resolveCategoryPairWithTitle(String groupHint, String categoryHint, String title, String bodyText) {
        List<JobCategory> all = categoryMapper.selectList(
                new LambdaQueryWrapper<JobCategory>().orderByAsc(JobCategory::getSortOrder));
        Map<Long, JobCategory> byId = all.stream().collect(Collectors.toMap(JobCategory::getId, c -> c));
        List<JobCategory> level2 = all.stream().filter(c -> c.getLevel() != null && c.getLevel() == 2).toList();
        List<JobCategory> level1 = all.stream().filter(c -> c.getLevel() != null && c.getLevel() == 1).toList();

        // 1. Direct match on categoryHint
        if (categoryHint != null && !categoryHint.isBlank()) {
            String ch = categoryHint.trim();
            for (JobCategory c : level2) {
                if (c.getName().equalsIgnoreCase(ch)) {
                    JobCategory parent = byId.get(c.getParentId());
                    return new String[]{parent != null ? parent.getName() : "互联网与IT技术", c.getName()};
                }
            }
        }

        String headLower = ((title == null ? "" : title) + " " + (categoryHint == null ? "" : categoryHint)).toLowerCase(Locale.ROOT);
        String bodyLower = ((groupHint == null ? "" : groupHint) + " " + (bodyText == null ? "" : bodyText)).toLowerCase(Locale.ROOT);

        JobCategory best = null;
        int bestScore = 0;
        for (JobCategory c : level2) {
            int headScore = scoreCategoryAgainstText(c, headLower);
            int bodyScore = scoreCategoryAgainstText(c, bodyLower);
            int score = headScore * 4 + bodyScore;
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }

        if (best != null && bestScore >= 3) {
            JobCategory parent = byId.get(best.getParentId());
            return new String[]{parent != null ? parent.getName() : "互联网与IT技术", best.getName()};
        }

        // 3. Fallback by groupHint if valid
        if (groupHint != null && !groupHint.isBlank()) {
            for (JobCategory g : level1) {
                if (g.getName().equals(groupHint.trim())) {
                    JobCategory firstChild = level2.stream()
                            .filter(c -> Objects.equals(c.getParentId(), g.getId()))
                            .findFirst().orElse(null);
                    return new String[]{g.getName(), firstChild != null ? firstChild.getName() : "综合岗位"};
                }
            }
        }

        return new String[]{"互联网与IT技术", "后端开发"};
    }

    /**
     * Maps Chinese resume intent/position/skills into bilingual English search keywords for international open APIs.
     */
    public String toEnglishSearchQuery(String chineseIntent) {
        if (chineseIntent == null || chineseIntent.isBlank()) return "developer";
        String s = chineseIntent.toLowerCase(Locale.ROOT);
        if (s.contains("会计") || s.contains("审计") || s.contains("税务") || s.contains("财务") || s.contains("cpa")) return "accounting finance";
        if (s.contains("金融") || s.contains("证券") || s.contains("投行") || s.contains("风控") || s.contains("量化")) return "finance risk analyst";
        if (s.contains("人事") || s.contains("hr") || s.contains("招聘") || s.contains("薪酬") || s.contains("行政")) return "human resources recruiting";
        if (s.contains("跨境") || s.contains("电商") || s.contains("亚马逊") || s.contains("新媒体") || s.contains("小红书") || s.contains("抖音") || s.contains("运营")) return "marketing social media ecommerce";
        if (s.contains("市场") || s.contains("品牌") || s.contains("公关") || s.contains("投放") || s.contains("文案")) return "marketing brand content";
        if (s.contains("销售") || s.contains("商务") || s.contains("客户成功") || s.contains("客服") || s.contains("售前")) return "sales customer success";
        if (s.contains("ui") || s.contains("ux") || s.contains("设计") || s.contains("剪辑") || s.contains("视频")) return "design ux";
        if (s.contains("产品经理") || s.contains("项目经理") || s.contains("pmo")) return "product manager";
        if (s.contains("前端") || s.contains("vue") || s.contains("react") || s.contains("typescript")) return "frontend react vue";
        if (s.contains("算法") || s.contains("大模型") || s.contains("nlp") || s.contains("llm") || s.contains("ai")) return "ai machine learning";
        if (s.contains("数据") || s.contains("sql") || s.contains("bi") || s.contains("spark")) return "data analyst";
        if (s.contains("测试") || s.contains("qa") || s.contains("pytest")) return "qa engineer";
        if (s.contains("运维") || s.contains("devops") || s.contains("安全") || s.contains("云")) return "devops security";
        if (s.contains("移动") || s.contains("android") || s.contains("ios") || s.contains("flutter")) return "mobile developer";
        if (s.contains("嵌入式") || s.contains("硬件") || s.contains("pcb") || s.contains("芯片") || s.contains("fpga")) return "embedded hardware";
        if (s.contains("机械") || s.contains("电气") || s.contains("plc") || s.contains("制造") || s.contains("汽车")) return "engineering";
        if (s.contains("供应链") || s.contains("采购") || s.contains("物流") || s.contains("外贸")) return "operations supply chain";
        if (s.contains("医疗") || s.contains("医药") || s.contains("临床") || s.contains("护理") || s.contains("生物")) return "healthcare medical";
        if (s.contains("教育") || s.contains("教师") || s.contains("教研") || s.contains("讲师") || s.contains("科研")) return "education teaching";
        if (s.contains("法务") || s.contains("律师") || s.contains("合规") || s.contains("咨询")) return "legal compliance";
        if (s.contains("java") || s.contains("spring") || s.contains("后端") || s.contains("python") || s.contains("go")) return "backend java python";
        return "software engineer";
    }

    private int scoreCategoryAgainstText(JobCategory c, String lowerText) {
        if (lowerText == null || lowerText.isBlank()) return 0;
        int score = 0;
        String nameLower = c.getName().toLowerCase(Locale.ROOT);
        if (containsTerm(lowerText, nameLower)) score += 6;
        if (c.getSearchKeywords() != null) {
            for (String kw : c.getSearchKeywords().toLowerCase(Locale.ROOT).split("\\s+")) {
                if (kw.length() >= 2 && containsTerm(lowerText, kw)) {
                    score += kw.length() >= 4 ? 3 : 2;
                }
            }
        }
        score += chineseRuleBonus(c.getCode(), lowerText);
        return score;
    }

    private int chineseRuleBonus(String code, String s) {
        return switch (code) {
            case "ACC_GL" -> countAny(s, "会计", "总账", "报税", "凭证", "用友", "金蝶", "财务专员", "accounting", "accountant", "bookkeeper");
            case "ACC_FPNA" -> countAny(s, "财务分析", "财务bp", "预算", "sap fico", "经营分析", "financial controller", "fp&a", "financial operations", "finance manager");
            case "ACC_AUDIT" -> countAny(s, "审计", "底稿", "ipo", "事务所", "cpa", "auditor");
            case "ACC_TAX" -> countAny(s, "税务", "纳税", "筹划");
            case "FIN_RESEARCH" -> countAny(s, "行业研究", "行研", "估值", "券商", "研报", "wind", "equity research");
            case "FIN_QUANT" -> countAny(s, "量化", "多因子", "高频交易", "金融工程", "quant");
            case "FIN_RISK" -> countAny(s, "风控", "反欺诈", "信贷", "评分卡", "frm", "risk analyst");
            case "HR_BP" -> countAny(s, "hrbp", "人力资源", "组织诊断", "human resources", "people partner");
            case "HR_RECRUIT" -> countAny(s, "猎头", "人才寻访", "招聘专员", "招聘经理", "recruiter", "talent acquisition");
            case "HR_COMP" -> countAny(s, "算薪", "社保公积金", "薪酬绩效", "compensation");
            case "HR_ADMIN_EXEC" -> countAny(s, "行政", "总裁助理", "总助", "公文", "executive assistant");
            case "OPS_SOCIAL" -> countAny(s, "新媒体", "小红书", "抖音", "公众号", "种草", "content reviewer", "community moderator", "social media");
            case "OPS_CROSSBORDER" -> countAny(s, "跨境", "亚马逊", "amazon", "tiktok", "独立站", "shopify");
            case "OPS_ECOM" -> countAny(s, "电商运营", "淘宝", "天猫", "拼多多", "店铺运营", "ecommerce");
            case "MKT_GROWTH" -> countAny(s, "信息流", "投放", "千川", "获客", "seo", "sem", "paid media");
            case "MKT_PR" -> countAny(s, "品牌", "公关", "整合营销", "媒介", "copywriter", "copywriting", "content writer");
            case "SAL_KA" -> countAny(s, "大客户销售", "销售代表", "成单", "b2b", "account executive");
            case "SAL_CSM" -> countAny(s, "客户成功", "续费", "csm", "customer success");
            case "SAL_PRESALES" -> countAny(s, "售前", "解决方案", "标书", "solutions architect", "presales");
            case "SAL_SUPPORT" -> countAny(s, "客服", "客诉", "工单", "customer support", "produktspezialist", "support specialist");
            case "HW_EMBEDDED" -> countAny(s, "嵌入式", "stm32", "单片机", "rtos", "固件", "embedded", "firmware");
            case "HW_ENGINEER" -> countAny(s, "硬件工程师", "pcb", "原理图", "电路");
            case "HW_IC" -> countAny(s, "芯片", "ic设计", "verilog", "fpga", "半导体", "asic");
            case "MFG_MECH" -> countAny(s, "机械", "solidworks", "结构设计", "autocad", "模具");
            case "MFG_ELEC" -> countAny(s, "电气", "plc", "自动化控制", "伺服");
            case "MFG_QA" -> countAny(s, "质量管理", "品质", "iso9001", "精益生产", "ipqc");
            case "SCM_PROC" -> countAny(s, "采购", "供应商", "寻源", "比价", "procurement");
            case "SCM_LOG" -> countAny(s, "仓储", "物流", "wms", "干线", "logistics");
            case "SCM_TRADE" -> countAny(s, "外贸", "跟单", "报关", "船务");
            case "MED_CRA" -> countAny(s, "临床", "cra", "crc", "gcp", "clinical");
            case "MED_BIOTECH" -> countAny(s, "生物医药", "药物研发", "hplc", "细胞", "单抗", "biotech");
            case "MED_DEVICE" -> countAny(s, "医疗器械", "nmpa", "医药代表", "药师");
            case "EDU_TEACH" -> countAny(s, "教师", "授课", "教师资格", "中学", "teacher", "tutor");
            case "EDU_TRAINER" -> countAny(s, "讲师", "实训", "编程教学", "trainer");
            case "EDU_RESEARCH" -> countAny(s, "科研助理", "课题组", "spss", "论文");
            case "PRO_LEGAL" -> countAny(s, "法务", "律师", "合同审查", "法考", "合规", "legal", "counsel");
            case "PRO_CONSULT" -> countAny(s, "管理咨询", "战略咨询", "商业分析", "consultant");
            case "PRO_ARCH" -> countAny(s, "建筑", "bim", "revit", "造价", "广联达", "土木");
            case "PRO_MEDIA" -> countAny(s, "编导", "节目", "纪录片", "传媒", "酒店", "门店");
            case "DES_VIDEO" -> countAny(s, "剪辑", "premiere", "after effects", "后期", "video editor");
            case "DES_UIUX" -> countAny(s, "ui/ux", "ux设计", "交互设计", "figma", "product designer", "ui designer", "ux designer");
            case "PROD_AI_PM" -> countAny(s, "ai产品", "aigc产品", "大模型产品", "ai product manager");
            case "PROD_PMO" -> countAny(s, "项目经理", "pmo", "pmp", "project manager");
            case "PROD_PM" -> countAny(s, "产品经理", "prd", "axure", "product manager");
            case "TECH_BACKEND" -> countAny(s, "后端", "java", "spring", "golang", "php", "服务端", "wordpress", "backend", "full-stack", "fullstack");
            case "TECH_FRONTEND" -> countAny(s, "前端", "vue", "react", "web前端", "typescript", "frontend", "front-end");
            case "TECH_AI" -> countAny(s, "算法", "大模型", "llm", "nlp", "rag", "pytorch", "ai infra", "machine learning", "deep learning");
            case "TECH_DATA" -> countAny(s, "数据分析", "大数据", "spark", "flink", "数仓", "data analyst", "data engineer", "business intelligence");
            case "TECH_QA" -> countAny(s, "测试", "pytest", "jmeter", "qa engineer", "sdet");
            case "TECH_DEVOPS" -> countAny(s, "运维", "devops", "网络安全", "渗透", "k8s", "sre");
            case "TECH_MOBILE" -> countAny(s, "android", "ios", "flutter", "鸿蒙", "小程序", "移动开发", "mobile developer");
            default -> 0;
        };
    }

    private int countAny(String text, String... keys) {
        int score = 0;
        for (String k : keys) {
            if (containsTerm(text, k)) score += 3;
        }
        return score;
    }

    private boolean containsTerm(String lowerText, String term) {
        if (term == null || term.isEmpty()) return false;
        if (term.matches("^[a-z0-9.+#/\\-\\s&]+$")) {
            return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(term) + "(?![a-z0-9])").matcher(lowerText).find();
        }
        return lowerText.contains(term);
    }
}
