package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.JobDetailVO;
import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.entity.*;
import com.bishe.resume.mapper.*;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Job Application, Favorites & Interview Lifecycle Service:
 * PENDING (待筛选) -> SCREENED (初筛通过) -> INTERVIEW (邀请面试 + 学生确认/改期) -> OFFER (录用) / REJECTED (不合适)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplicationService {
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Set<String> VALID_HR_STATUSES = Set.of("PENDING", "SCREENED", "INTERVIEW", "OFFER", "REJECTED");
    private static final Map<String, Set<String>> ALLOWED_STATUS_TRANSITIONS = Map.of(
            "PENDING", Set.of("PENDING", "SCREENED", "INTERVIEW", "OFFER", "REJECTED"),
            "SCREENED", Set.of("SCREENED", "INTERVIEW", "OFFER", "REJECTED"),
            "INTERVIEW", Set.of("INTERVIEW", "OFFER", "REJECTED"),
            "OFFER", Set.of("OFFER"),
            "REJECTED", Set.of("REJECTED")
    );

    private final JobApplicationMapper applicationMapper;
    private final JobMapper jobMapper;
    private final CompanyMapper companyMapper;
    private final ResumeMapper resumeMapper;
    private final ResumeEducationMapper educationMapper;
    private final ResumeSkillMapper resumeSkillMapper;
    private final MatchResultMapper matchResultMapper;
    private final UserJobBehaviorMapper behaviorMapper;
    private final SysUserMapper sysUserMapper;

    private final MatchEngineService matchEngineService;
    private final JobService jobService;
    private final JobProfileService jobProfileService;

    /**
     * Student applies to a published job with a resume, capturing live 6D match score snapshot & timeline.
     */
    @Transactional
    public Map<String, Object> applyToJob(Long jobId, Long resumeId, CurrentUser currentUser) {
        if (jobId == null) throw new BusinessException(400, "请选择要投递的岗位");
        Job job = jobMapper.selectById(jobId);
        if (job == null) throw new BusinessException(404, "岗位不存在");
        if (!"PUBLISHED".equals(job.getStatus())) {
            throw new BusinessException(400, "该岗位暂未发布或已下架，无法投递");
        }

        Resume resume = resolveResumeForApply(resumeId, currentUser);
        if (resume == null) {
            throw new BusinessException(400, "您还没有结构化简历，请先上传解析或创建一份简历");
        }
        Long studentUserId = resume.getUserId();

        Long dup = applicationMapper.selectCount(new LambdaQueryWrapper<JobApplication>()
                .eq(JobApplication::getJobId, jobId)
                .eq(JobApplication::getStudentUserId, studentUserId));
        if (dup > 0) {
            throw new BusinessException(400, "您已经投递过该岗位，请在「我的投递与收藏」查看进度");
        }

        // Compute fresh 6D match snapshot
        MatchItemVO match = matchEngineService.evaluateSinglePair(resume.getId(), jobId, currentUser);

        List<Map<String, Object>> timeline = new ArrayList<>();
        timeline.add(timelineEvent("PENDING",
                nvl(resume.getCandidateName(), resolveActorName(currentUser)),
                String.format("投递简历《%s》，系统六维匹配快照 %.1f 分", resume.getTitle(), match.getTotalScore())));

        JobApplication app = new JobApplication();
        app.setJobId(jobId);
        app.setResumeId(resume.getId());
        app.setStudentUserId(studentUserId);
        app.setHrUserId(job.getHrUserId());
        app.setMatchScoreSnapshot(BigDecimal.valueOf(match.getTotalScore()));
        app.setStatus("PENDING");
        app.setStudentConfirmStatus("NONE");
        app.setInterviewLocation("");
        app.setInterviewNote("");
        app.setHrRemark("");
        app.setTimelineJson(JsonUtil.toJson(timeline));
        applicationMapper.insert(app);

        jobMapper.incrementApplyCount(jobId);
        job.setApplyCount((job.getApplyCount() == null ? 0 : job.getApplyCount()) + 1);

        jobService.recordBehavior(studentUserId, jobId, "APPLY");
        jobProfileService.evictResumeMatchCaches(resume.getId());

        return enrichStudentApplication(app, job, companyMapper.selectById(job.getCompanyId()), resume);
    }

    /**
     * Student views their own applications + favorited jobs list + status counts.
     */
    public Map<String, Object> listStudentApplicationsAndFavorites(CurrentUser currentUser) {
        Long uid = currentUser.getUserId();
        boolean isAdmin = "ADMIN".equals(currentUser.getRole());

        LambdaQueryWrapper<JobApplication> qw = new LambdaQueryWrapper<JobApplication>()
                .orderByDesc(JobApplication::getUpdatedAt);
        if (!isAdmin) {
            qw.eq(JobApplication::getStudentUserId, uid);
        }
        List<JobApplication> apps = applicationMapper.selectList(qw);

        Set<Long> jobIds = apps.stream().map(JobApplication::getJobId).collect(Collectors.toSet());
        Set<Long> resumeIds = apps.stream().map(JobApplication::getResumeId).collect(Collectors.toSet());

        // Load favorites
        List<UserJobBehavior> favBehaviors = behaviorMapper.selectList(new LambdaQueryWrapper<UserJobBehavior>()
                .eq(UserJobBehavior::getUserId, uid)
                .eq(UserJobBehavior::getAction, "FAVORITE")
                .orderByDesc(UserJobBehavior::getCreatedAt));
        List<Long> favJobIds = favBehaviors.stream().map(UserJobBehavior::getJobId).distinct().toList();
        jobIds.addAll(favJobIds);

        Map<Long, Job> jobMap = jobIds.isEmpty() ? Map.of() :
                jobMapper.selectBatchIds(jobIds).stream().collect(Collectors.toMap(Job::getId, j -> j));
        Set<Long> companyIds = jobMap.values().stream().map(Job::getCompanyId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Company> companyMap = companyIds.isEmpty() ? Map.of() :
                companyMapper.selectBatchIds(companyIds).stream().collect(Collectors.toMap(Company::getId, c -> c));
        Map<Long, Resume> resumeMap = resumeIds.isEmpty() ? Map.of() :
                resumeMapper.selectBatchIds(resumeIds).stream().collect(Collectors.toMap(Resume::getId, r -> r));

        List<Map<String, Object>> appVos = new ArrayList<>();
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (String st : List.of("PENDING", "SCREENED", "INTERVIEW", "OFFER", "REJECTED")) {
            statusCounts.put(st, 0L);
        }
        Set<Long> appliedJobIdSet = new HashSet<>();
        for (JobApplication a : apps) {
            appliedJobIdSet.add(a.getJobId());
            statusCounts.merge(a.getStatus(), 1L, Long::sum);
            Job j = jobMap.get(a.getJobId());
            Company c = j == null ? null : companyMap.get(j.getCompanyId());
            appVos.add(enrichStudentApplication(a, j, c, resumeMap.get(a.getResumeId())));
        }

        List<Job> favJobs = favJobIds.stream().map(jobMap::get).filter(Objects::nonNull).toList();
        List<JobDetailVO> favDetailList = jobService.enrichJobs(favJobs, currentUser);
        List<Map<String, Object>> favVos = new ArrayList<>();
        for (JobDetailVO jd : favDetailList) {
            Map<String, Object> fm = new LinkedHashMap<>();
            fm.put("jobDetail", jd);
            fm.put("applied", appliedJobIdSet.contains(jd.getJob().getId()));
            favVos.add(fm);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("applications", appVos);
        resp.put("favorites", favVos);
        resp.put("statusCounts", statusCounts);
        resp.put("appliedJobIds", appliedJobIdSet);
        return resp;
    }

    /**
     * Student confirms or requests reschedule for an interview invitation.
     */
    @Transactional
    public Map<String, Object> confirmInterview(Long appId, String confirmStatus, String note, CurrentUser currentUser) {
        JobApplication app = applicationMapper.selectById(appId);
        if (app == null) throw new BusinessException(404, "投递记录不存在");
        if (!"ADMIN".equals(currentUser.getRole()) && !Objects.equals(app.getStudentUserId(), currentUser.getUserId())) {
            throw new BusinessException(403, "无权操作他人投递记录");
        }
        if (!"INTERVIEW".equals(app.getStatus())) {
            throw new BusinessException(400, "当前阶段尚未处于面试邀请状态");
        }
        String cs = confirmStatus == null ? "CONFIRMED" : confirmStatus.trim().toUpperCase(Locale.ROOT);
        if (!List.of("CONFIRMED", "RESCHEDULE").contains(cs)) {
            throw new BusinessException(400, "非法确认状态");
        }

        app.setStudentConfirmStatus(cs);
        List<Map<String, Object>> timeline = parseTimeline(app.getTimelineJson());
        String actionText = "CONFIRMED".equals(cs)
                ? "学生已确认准时参加面试" + (note != null && !note.isBlank() ? "（备注：" + note.trim() + "）" : "")
                : "学生申请调整面试时间" + (note != null && !note.isBlank() ? "（说明：" + note.trim() + "）" : "");
        timeline.add(timelineEvent("INTERVIEW_" + cs, resolveActorName(currentUser), actionText));
        app.setTimelineJson(JsonUtil.toJson(timeline));
        applicationMapper.updateById(app);

        Job j = jobMapper.selectById(app.getJobId());
        return enrichStudentApplication(app, j, j == null ? null : companyMapper.selectById(j.getCompanyId()),
                resumeMapper.selectById(app.getResumeId()));
    }

    /**
     * HR views received applications with candidate match score snapshot & skill gap summary.
     */
    public Map<String, Object> listHrApplications(Long jobId, String status, String sortBy, CurrentUser hr) {
        LambdaQueryWrapper<JobApplication> baseQw = new LambdaQueryWrapper<>();
        if (!"ADMIN".equals(hr.getRole())) {
            baseQw.eq(JobApplication::getHrUserId, hr.getUserId());
        }
        if (jobId != null) {
            baseQw.eq(JobApplication::getJobId, jobId);
        }
        if ("score".equalsIgnoreCase(sortBy)) {
            baseQw.orderByDesc(JobApplication::getMatchScoreSnapshot).orderByDesc(JobApplication::getCreatedAt);
        } else {
            baseQw.orderByDesc(JobApplication::getUpdatedAt);
        }

        // Compute status counts BEFORE applying status filter so tab counters remain accurate
        List<JobApplication> allApps = applicationMapper.selectList(baseQw);
        Map<String, Long> counts = emptyStatusCounts();
        for (JobApplication a : allApps) {
            counts.merge(a.getStatus(), 1L, Long::sum);
        }

        String filterStatus = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status))
                ? status.trim().toUpperCase(Locale.ROOT)
                : "";
        List<JobApplication> apps = filterStatus.isEmpty()
                ? allApps
                : allApps.stream().filter(a -> filterStatus.equals(a.getStatus())).toList();

        if (apps.isEmpty()) {
            Map<String, Object> emptyResp = new LinkedHashMap<>();
            emptyResp.put("total", 0);
            emptyResp.put("statusCounts", counts);
            emptyResp.put("items", List.of());
            return emptyResp;
        }

        Set<Long> jobIds = apps.stream().map(JobApplication::getJobId).collect(Collectors.toSet());
        Set<Long> resumeIds = apps.stream().map(JobApplication::getResumeId).collect(Collectors.toSet());

        Map<Long, Job> jobMap = jobMapper.selectBatchIds(jobIds).stream().collect(Collectors.toMap(Job::getId, j -> j));
        Map<Long, Resume> resumeMap = resumeMapper.selectBatchIds(resumeIds).stream().collect(Collectors.toMap(Resume::getId, r -> r));
        Map<Long, List<ResumeEducation>> eduMap = educationMapper.selectList(
                new LambdaQueryWrapper<ResumeEducation>().in(ResumeEducation::getResumeId, resumeIds)
        ).stream().collect(Collectors.groupingBy(ResumeEducation::getResumeId));
        Map<Long, List<ResumeSkill>> skillMap = resumeSkillMapper.selectList(
                new LambdaQueryWrapper<ResumeSkill>().in(ResumeSkill::getResumeId, resumeIds)
        ).stream().collect(Collectors.groupingBy(ResumeSkill::getResumeId));
        Map<String, MatchResult> matchMap = matchResultMapper.selectList(
                new LambdaQueryWrapper<MatchResult>()
                        .in(MatchResult::getResumeId, resumeIds)
                        .in(MatchResult::getJobId, jobIds)
        ).stream().collect(Collectors.toMap(m -> m.getResumeId() + ":" + m.getJobId(), m -> m, (a, b) -> a));

        List<Map<String, Object>> items = new ArrayList<>();
        for (JobApplication app : apps) {
            Job j = jobMap.get(app.getJobId());
            Resume r = resumeMap.get(app.getResumeId());
            List<ResumeEducation> edus = eduMap.getOrDefault(app.getResumeId(), List.of());
            List<ResumeSkill> skills = skillMap.getOrDefault(app.getResumeId(), List.of());
            MatchResult mr = matchMap.get(app.getResumeId() + ":" + app.getJobId());
            List<Map<String, Object>> timeline = parseTimeline(app.getTimelineJson());
            String latestRescheduleNote = extractLatestStudentNote(timeline, "INTERVIEW_RESCHEDULE");
            String latestStudentNote = extractLatestStudentNote(timeline, null);

            Map<String, Object> vo = new LinkedHashMap<>();
            vo.put("id", app.getId());
            vo.put("jobId", app.getJobId());
            vo.put("jobTitle", j == null ? "岗位 #" + app.getJobId() : j.getTitle());
            vo.put("jobCity", j == null ? "" : j.getCity());
            vo.put("jobSalary", j == null ? "" : j.getSalaryMin() + "-" + j.getSalaryMax() + "K");
            vo.put("resumeId", app.getResumeId());
            vo.put("candidateName", r == null ? "候选人" : r.getCandidateName());
            vo.put("degreeName", r == null ? "" : r.getHighestDegreeName());
            vo.put("totalExpYears", r == null ? BigDecimal.ZERO : r.getTotalExpYears());
            vo.put("expectedCity", r == null ? "" : r.getExpectedCity());
            vo.put("expectedSalary", r == null ? "" : r.getExpectedSalaryMin() + "-" + r.getExpectedSalaryMax() + "K");
            vo.put("schoolName", edus.isEmpty() ? "" : edus.get(0).getSchoolName());
            vo.put("major", edus.isEmpty() ? "" : edus.get(0).getMajor());
            vo.put("candidateSkills", skills.stream().map(ResumeSkill::getNormalizedName).limit(8).toList());
            vo.put("matchScoreSnapshot", app.getMatchScoreSnapshot());
            vo.put("matchedSkills", mr == null ? List.of() : JsonUtil.parseStringList(mr.getMatchedSkillsJson()));
            vo.put("missingSkills", mr == null ? List.of() : JsonUtil.parseStringList(mr.getMissingSkillsJson()));
            vo.put("ruleSummary", mr == null ? "" : nvl(mr.getRuleSummary(), ""));
            vo.put("status", app.getStatus());
            vo.put("interviewTime", app.getInterviewTime() == null ? "" : app.getInterviewTime().format(DT_FMT));
            vo.put("interviewLocation", nvl(app.getInterviewLocation(), ""));
            vo.put("interviewNote", nvl(app.getInterviewNote(), ""));
            vo.put("studentConfirmStatus", app.getStudentConfirmStatus());
            vo.put("latestRescheduleNote", latestRescheduleNote);
            vo.put("latestStudentNote", latestStudentNote);
            vo.put("hrRemark", nvl(app.getHrRemark(), ""));
            vo.put("timeline", timeline);
            vo.put("createdAt", app.getCreatedAt() == null ? "" : app.getCreatedAt().format(DT_FMT));
            vo.put("updatedAt", app.getUpdatedAt() == null ? "" : app.getUpdatedAt().format(DT_FMT));
            items.add(vo);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("total", items.size());
        resp.put("statusCounts", counts);
        resp.put("items", items);
        return resp;
    }

    private String extractLatestStudentNote(List<Map<String, Object>> timeline, String exactStatus) {
        if (timeline == null || timeline.isEmpty()) return "";
        for (int i = timeline.size() - 1; i >= 0; i--) {
            Map<String, Object> ev = timeline.get(i);
            String st = String.valueOf(ev.getOrDefault("status", ""));
            boolean match = exactStatus != null
                    ? exactStatus.equals(st)
                    : ("INTERVIEW_RESCHEDULE".equals(st) || "INTERVIEW_CONFIRMED".equals(st));
            if (match) {
                return String.valueOf(ev.getOrDefault("note", ""));
            }
        }
        return "";
    }

    /**
     * HR advances an application status (SCREENED / INTERVIEW / OFFER / REJECTED) and records timeline.
     */
    @Transactional
    public Map<String, Object> updateApplicationStatus(
            Long appId,
            String targetStatus,
            String interviewTimeStr,
            String interviewLocation,
            String interviewNote,
            String hrRemark,
            CurrentUser hr) {
        JobApplication app = applicationMapper.selectById(appId);
        if (app == null) throw new BusinessException(404, "投递记录不存在");
        if (!"ADMIN".equals(hr.getRole()) && !Objects.equals(app.getHrUserId(), hr.getUserId())) {
            throw new BusinessException(403, "无权操作其他 HR 的投递记录");
        }
        String st = targetStatus == null ? "" : targetStatus.trim().toUpperCase(Locale.ROOT);
        if (!VALID_HR_STATUSES.contains(st)) {
            throw new BusinessException(400, "非法投递状态: " + targetStatus);
        }
        String current = app.getStatus() == null ? "PENDING" : app.getStatus().trim().toUpperCase(Locale.ROOT);
        Set<String> allowed = ALLOWED_STATUS_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(st)) {
            throw new BusinessException(400, "当前状态 [" + current + "] 不可流转至 [" + st + "]");
        }

        app.setStatus(st);
        if (hrRemark != null) app.setHrRemark(hrRemark.trim());

        String detailNote;
        if ("INTERVIEW".equals(st)) {
            if (interviewTimeStr != null && !interviewTimeStr.isBlank()) {
                app.setInterviewTime(parseDateTimeFlex(interviewTimeStr.trim()));
            }
            if (interviewLocation != null) app.setInterviewLocation(interviewLocation.trim());
            if (interviewNote != null) app.setInterviewNote(interviewNote.trim());
            app.setStudentConfirmStatus("NONE");
            detailNote = String.format("发出面试邀请：时间 %s，地点/链接：%s%s",
                    app.getInterviewTime() == null ? "待定" : app.getInterviewTime().format(DT_FMT),
                    nvl(app.getInterviewLocation(), "线上视频面试"),
                    app.getInterviewNote() != null && !app.getInterviewNote().isBlank() ? "（" + app.getInterviewNote() + "）" : "");
        } else {
            detailNote = switch (st) {
                case "SCREENED" -> "HR 初筛通过，进入复核/面试安排环节";
                case "OFFER" -> "恭喜！HR 已发送录用（Offer）意向";
                case "REJECTED" -> "本轮评估暂不匹配" + (hrRemark != null && !hrRemark.isBlank() ? "（" + hrRemark.trim() + "）" : "");
                default -> "状态更新为 " + st;
            };
            if (!"REJECTED".equals(st) && hrRemark != null && !hrRemark.isBlank()) {
                detailNote += "；备注：" + hrRemark.trim();
            }
        }

        List<Map<String, Object>> timeline = parseTimeline(app.getTimelineJson());
        timeline.add(timelineEvent(st, resolveActorName(hr), detailNote));
        app.setTimelineJson(JsonUtil.toJson(timeline));
        applicationMapper.updateById(app);

        return Map.of("id", app.getId(), "status", app.getStatus(), "timeline", timeline);
    }

    private Map<String, Object> enrichStudentApplication(JobApplication app, Job job, Company company, Resume resume) {
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("id", app.getId());
        vo.put("jobId", app.getJobId());
        vo.put("resumeId", app.getResumeId());
        vo.put("resumeTitle", resume == null ? "我的简历" : resume.getTitle());
        vo.put("candidateName", resume == null ? "" : resume.getCandidateName());
        if (job != null) {
            vo.put("jobTitle", job.getTitle());
            vo.put("jobCity", job.getCity());
            vo.put("categoryGroup", job.getCategoryGroup());
            vo.put("category", job.getCategory());
            vo.put("salaryRange", job.getSalaryMin() + "-" + job.getSalaryMax() + "K");
            vo.put("jobType", job.getJobType());
        }
        if (company != null) {
            vo.put("companyName", company.getName());
            vo.put("companyShortName", company.getShortName());
        }
        vo.put("matchScoreSnapshot", app.getMatchScoreSnapshot());
        vo.put("status", app.getStatus());
        vo.put("interviewTime", app.getInterviewTime() == null ? "" : app.getInterviewTime().format(DT_FMT));
        vo.put("interviewLocation", nvl(app.getInterviewLocation(), ""));
        vo.put("interviewNote", nvl(app.getInterviewNote(), ""));
        vo.put("studentConfirmStatus", app.getStudentConfirmStatus());
        vo.put("hrRemark", nvl(app.getHrRemark(), ""));
        vo.put("timeline", parseTimeline(app.getTimelineJson()));
        vo.put("createdAt", app.getCreatedAt() == null ? "" : app.getCreatedAt().format(DT_FMT));
        vo.put("updatedAt", app.getUpdatedAt() == null ? "" : app.getUpdatedAt().format(DT_FMT));
        return vo;
    }

    private Resume resolveResumeForApply(Long resumeId, CurrentUser user) {
        if (resumeId != null) {
            Resume r = resumeMapper.selectById(resumeId);
            if (r == null) throw new BusinessException(404, "简历不存在");
            if (!"ADMIN".equals(user.getRole()) && !Objects.equals(r.getUserId(), user.getUserId())) {
                throw new BusinessException(403, "不能使用他人简历投递");
            }
            return r;
        }
        List<Resume> list = resumeMapper.selectList(new LambdaQueryWrapper<Resume>()
                .eq(Resume::getUserId, user.getUserId())
                .orderByDesc(Resume::getIsDefault)
                .orderByDesc(Resume::getUpdatedAt));
        if (!list.isEmpty()) return list.get(0);
        if ("ADMIN".equals(user.getRole())) {
            List<Resume> any = resumeMapper.selectList(new LambdaQueryWrapper<Resume>().orderByAsc(Resume::getId).last("LIMIT 1"));
            return any.isEmpty() ? null : any.get(0);
        }
        return null;
    }

    private Map<String, Object> timelineEvent(String status, String actor, String note) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("time", LocalDateTime.now().format(DT_FMT));
        ev.put("status", status);
        ev.put("actor", nvl(actor, "系统"));
        ev.put("note", note);
        return ev;
    }

    private List<Map<String, Object>> parseTimeline(String json) {
        List<Map<String, Object>> list = JsonUtil.fromJson(json, new TypeReference<>() {});
        return list == null ? new ArrayList<>() : new ArrayList<>(list);
    }

    private Map<String, Long> emptyStatusCounts() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("PENDING", 0L);
        m.put("SCREENED", 0L);
        m.put("INTERVIEW", 0L);
        m.put("OFFER", 0L);
        m.put("REJECTED", 0L);
        return m;
    }

    private LocalDateTime parseDateTimeFlex(String s) {
        String clean = s.replace("T", " ").trim();
        for (String pat : List.of("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm")) {
            try {
                return LocalDateTime.parse(clean, DateTimeFormatter.ofPattern(pat));
            } catch (Exception ignored) {}
        }
        throw new BusinessException(400, "面试时间格式不正确，请使用 yyyy-MM-dd HH:mm 格式");
    }

    private String resolveActorName(CurrentUser user) {
        if (user == null) return "系统";
        SysUser u = sysUserMapper.selectById(user.getUserId());
        if (u != null && u.getRealName() != null && !u.getRealName().isBlank()) {
            return u.getRealName();
        }
        return nvl(user.getUsername(), "系统");
    }

    private String nvl(String s, String def) {
        return (s == null || s.isBlank()) ? def : s.trim();
    }
}
