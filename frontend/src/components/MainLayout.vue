<template>
  <div class="app-shell">
    <!-- BOSS直聘风格深色顶部导航栏 -->
    <header class="top-nav">
      <div class="nav-inner">
        <div class="nav-left">
          <div class="brand" @click="router.push('/')">
            <span class="brand-badge">智聘</span>
            <span class="brand-title">AI 智能招聘</span>
          </div>
          <nav class="nav-links">
            <router-link to="/" class="nav-link" :class="{ active: route.path === '/' }">
              职位广场
            </router-link>
            <router-link
              v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'"
              to="/recommendations"
              class="nav-link"
              :class="{ active: route.path === '/recommendations' }"
            >
              智能推荐
            </router-link>
            <router-link
              v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'"
              to="/resume-advice"
              class="nav-link"
              :class="{ active: route.path === '/resume-advice' }"
            >
              简历优化
            </router-link>
            <router-link
              v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'"
              to="/resume-parse"
              class="nav-link"
              :class="{ active: route.path === '/resume-parse' }"
            >
              AI 简历解析
            </router-link>
            <router-link
              v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'"
              to="/talent-profile"
              class="nav-link"
              :class="{ active: route.path === '/talent-profile' }"
            >
              人才画像
            </router-link>
            <router-link
              v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'"
              to="/applications"
              class="nav-link"
              :class="{ active: route.path === '/applications' }"
            >
              投递与收藏
            </router-link>
            <router-link
              v-if="auth.role === 'HR' || auth.role === 'ADMIN'"
              to="/hr-jobs"
              class="nav-link"
              :class="{ active: route.path === '/hr-jobs' }"
            >
              HR 岗位
            </router-link>
            <router-link
              v-if="auth.role === 'HR' || auth.role === 'ADMIN'"
              to="/hr-candidates"
              class="nav-link"
              :class="{ active: route.path === '/hr-candidates' }"
            >
              候选人排序
            </router-link>
            <router-link
              v-if="auth.role === 'HR' || auth.role === 'ADMIN'"
              to="/hr-applications"
              class="nav-link"
              :class="{ active: route.path === '/hr-applications' }"
            >
              投递初筛
            </router-link>
            <router-link
              v-if="auth.role === 'ADMIN'"
              to="/admin"
              class="nav-link"
              :class="{ active: route.path === '/admin' }"
            >
              管理后台
            </router-link>
          </nav>
        </div>

        <div class="nav-right">
          <template v-if="auth.isLoggedIn">
            <el-tag size="small" effect="dark" :type="roleTagType" class="role-chip">
              {{ roleLabel }}
            </el-tag>
            <el-dropdown @command="handleCommand">
              <span class="user-trigger">
                <span class="avatar-dot">{{ (auth.user?.realName || '用').slice(0, 1) }}</span>
                <span class="user-name">{{ auth.user?.realName }}</span>
                <el-icon><ArrowDown /></el-icon>
              </span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item disabled>{{ auth.user?.username }}</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT'" command="recommend">AI 岗位推荐</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT'" command="advice">简历完善建议</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT'" command="parse">上传/解析简历</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT'" command="profile">我的人才画像</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT'" command="apps">我的投递与收藏</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'HR'" command="hr">岗位工作台</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'HR'" command="hr-cand">候选人检索与排序</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'HR'" command="hr-apps">投递初筛与面试</el-dropdown-item>
                  <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
          <template v-else>
            <el-button type="primary" round size="small" @click="router.push('/login')">
              登录 / 注册
            </el-button>
          </template>
        </div>
      </div>
    </header>

    <main class="main-body">
      <router-view />
    </main>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const roleLabel = computed(() => {
  if (auth.role === 'ADMIN') return '平台管理员'
  if (auth.role === 'HR') return '企业 HR'
  return '高校求职者'
})

const roleTagType = computed(() => {
  if (auth.role === 'ADMIN') return 'danger'
  if (auth.role === 'HR') return 'warning'
  return 'success'
})

function handleCommand(cmd) {
  if (cmd === 'logout') {
    auth.logout()
    router.push('/login')
  } else if (cmd === 'recommend') {
    router.push('/recommendations')
  } else if (cmd === 'advice') {
    router.push('/resume-advice')
  } else if (cmd === 'parse') {
    router.push('/resume-parse')
  } else if (cmd === 'profile') {
    router.push('/talent-profile')
  } else if (cmd === 'apps') {
    router.push('/applications')
  } else if (cmd === 'hr') {
    router.push('/hr-jobs')
  } else if (cmd === 'hr-cand') {
    router.push('/hr-candidates')
  } else if (cmd === 'hr-apps') {
    router.push('/hr-applications')
  }
}
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
.top-nav {
  position: sticky;
  top: 0;
  z-index: 100;
  height: 56px;
  background: var(--nav-bg);
  color: #fff;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.12);
}
.nav-inner {
  max-width: 1280px;
  height: 100%;
  margin: 0 auto;
  padding: 0 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.nav-left {
  display: flex;
  align-items: center;
  gap: 18px;
  min-width: 0;
}
.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  flex-shrink: 0;
}
.brand-badge {
  background: linear-gradient(135deg, #00d2cf, #00a6a7);
  color: #fff;
  font-weight: 800;
  font-size: 13px;
  padding: 3px 8px;
  border-radius: 6px;
  letter-spacing: 1px;
  white-space: nowrap;
}
.brand-title {
  font-size: 15px;
  font-weight: 600;
  color: #fff;
  white-space: nowrap;
}
.nav-links {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: nowrap;
  overflow-x: auto;
  scrollbar-width: none;
}
.nav-links::-webkit-scrollbar {
  display: none;
}
.nav-link {
  color: #cfd6e0;
  text-decoration: none;
  font-size: 13.5px;
  padding: 7px 10px;
  border-radius: 8px;
  transition: all 0.2s;
  position: relative;
  white-space: nowrap;
  flex-shrink: 0;
}
.nav-link:hover {
  color: #fff;
  background: rgba(255, 255, 255, 0.08);
}
.nav-link.active {
  color: var(--brand-primary);
  font-weight: 600;
}
.nav-link.active::after {
  content: '';
  position: absolute;
  left: 12px;
  right: 12px;
  bottom: 2px;
  height: 2px;
  background: var(--brand-primary);
  border-radius: 2px;
}
.nav-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}
.role-chip {
  border: none;
  white-space: nowrap;
}
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #fff;
  cursor: pointer;
  font-size: 13.5px;
  white-space: nowrap;
}
.user-name {
  white-space: nowrap;
}
.avatar-dot {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--brand-primary);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 13px;
}
.main-body {
  flex: 1;
}
</style>
