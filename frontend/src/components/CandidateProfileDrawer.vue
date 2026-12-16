<template>
  <el-drawer
    :model-value="modelValue"
    @update:model-value="$emit('update:modelValue', $event)"
    :title="drawerTitle"
    size="min(680px, 94vw)"
    destroy-on-close
  >
    <div v-if="loading" style="padding: 12px 0">
      <el-skeleton :rows="8" animated />
    </div>
    <div v-else-if="profile" class="cand-drawer">
      <div class="drawer-summary">
        <div class="summary-top">
          <h3>{{ profile.resume.candidateName || '候选人' }}</h3>
          <el-tag type="success" effect="dark" size="small">
            完整度 {{ profile.resume.completenessScore || 0 }}%
          </el-tag>
        </div>
        <p class="summary-meta">
          {{ profile.resume.highestDegreeName || '学历待补充' }} ·
          {{ profile.resume.totalExpYears || 0 }}年经验 ·
          意向 {{ profile.resume.expectedPosition || '不限' }}（{{ profile.resume.expectedCity || '不限' }}，{{ profile.resume.expectedSalaryMin }}-{{ profile.resume.expectedSalaryMax }}K）
        </p>
        <p v-if="profile.resume.profileSummary" class="summary-text">{{ profile.resume.profileSummary }}</p>
        <p v-if="profile.resume.phone || profile.resume.email" class="summary-contact">
          联系方式：{{ profile.resume.phone || '未公开' }} / {{ profile.resume.email || '未公开' }}
        </p>
      </div>

      <h4 class="d-title">标准化技能（{{ (profile.skills || []).length }}项）</h4>
      <div class="tag-group">
        <span v-for="s in profile.skills || []" :key="s.id || s.normalizedName" class="tag-pill teal">
          {{ s.normalizedName }} · {{ s.proficiency || '熟悉' }}
        </span>
        <span v-if="!(profile.skills || []).length" class="muted-empty">暂无技能标签</span>
      </div>

      <h4 class="d-title">教育经历</h4>
      <div v-for="e in profile.educations || []" :key="e.id" class="d-block">
        <b>{{ e.schoolName }}</b> · {{ e.major }}（{{ e.degreeName }}）
        <span class="d-date">{{ e.startDate }} ~ {{ e.endDate }}</span>
        <div v-if="e.gpaOrRank" class="d-sub">GPA / 排名：{{ e.gpaOrRank }}</div>
      </div>
      <div v-if="!(profile.educations || []).length" class="muted-empty">暂无教育经历</div>

      <h4 class="d-title">实习 / 工作经历</h4>
      <div v-for="ex in profile.experiences || []" :key="ex.id" class="d-block">
        <b>{{ ex.companyName }}</b> · {{ ex.jobTitle }}
        <span class="d-date">{{ ex.startDate }} ~ {{ ex.endDate }}</span>
        <p class="d-desc">{{ ex.description }}</p>
      </div>
      <div v-if="!(profile.experiences || []).length" class="muted-empty">暂无实习或工作经历</div>

      <h4 class="d-title">项目经历</h4>
      <div v-for="p in profile.projects || []" :key="p.id" class="d-block">
        <b>{{ p.projectName }}</b>
        <span v-if="p.roleName">（{{ p.roleName }}）</span>
        <span class="d-date">{{ p.startDate }} ~ {{ p.endDate }}</span>
        <div v-if="p.techStack" class="d-sub">技术栈：{{ p.techStack }}</div>
        <p class="d-desc">{{ p.description }}</p>
        <p v-if="p.achievements" class="d-ach">成果：{{ p.achievements }}</p>
      </div>
      <div v-if="!(profile.projects || []).length" class="muted-empty">暂无项目经历</div>

      <template v-if="profile.resume.selfSummary">
        <h4 class="d-title">自我评价</h4>
        <p class="d-desc">{{ profile.resume.selfSummary }}</p>
      </template>
    </div>
    <el-empty v-else description="未能加载候选人简历档案" :image-size="68" />
  </el-drawer>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import http from '../api/request'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  resumeId: { type: [Number, String], default: null }
})

defineEmits(['update:modelValue'])

const loading = ref(false)
const profile = ref(null)

const drawerTitle = computed(() =>
  profile.value?.resume?.candidateName
    ? `候选人完整档案 · ${profile.value.resume.candidateName}`
    : '候选人完整档案'
)

watch(
  () => [props.modelValue, props.resumeId],
  async ([visible, rid]) => {
    if (!visible) {
      profile.value = null
      return
    }
    if (!rid) return
    loading.value = true
    profile.value = null
    try {
      profile.value = await http.get(`/resumes/${rid}/profile`)
    } catch {
      profile.value = null
    } finally {
      loading.value = false
    }
  },
  { immediate: true }
)
</script>

<style scoped>
.cand-drawer {
  padding-bottom: 20px;
}
.drawer-summary {
  padding: 14px 16px;
  border-radius: 10px;
  background: #f6fbfb;
  border: 1px solid #d5f1f0;
  margin-bottom: 14px;
}
.summary-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.summary-top h3 {
  margin: 0;
  font-size: 18px;
}
.summary-meta {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--text-secondary);
}
.summary-text {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.65;
  color: var(--text-main);
}
.summary-contact {
  margin: 6px 0 0;
  font-size: 12.5px;
  color: var(--text-muted);
}
.d-title {
  margin: 16px 0 8px;
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-main);
  padding-left: 8px;
  border-left: 3px solid var(--brand-primary);
}
.tag-group {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.d-block {
  padding: 10px 12px;
  border-radius: 8px;
  background: #fafbfc;
  border: 1px solid var(--border-light);
  margin-bottom: 8px;
  font-size: 13.5px;
}
.d-date {
  float: right;
  font-size: 12px;
  color: var(--text-muted);
}
.d-sub {
  font-size: 12.5px;
  color: var(--brand-primary-dark);
  margin-top: 4px;
}
.d-desc {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.65;
  color: var(--text-secondary);
  white-space: pre-wrap;
}
.d-ach {
  margin: 4px 0 0;
  font-size: 13px;
  color: #0f766e;
  white-space: pre-wrap;
}
.muted-empty {
  font-size: 12.5px;
  color: var(--text-muted);
}
</style>
