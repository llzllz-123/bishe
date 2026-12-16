<template>
  <div class="app-shell">
    <header class="top-nav">
      <div class="nav-inner">
        <div class="nav-left">
          <button
            type="button"
            class="mobile-menu-btn"
            aria-label="打开导航菜单"
            @click="mobileMenuOpen = true"
          >
            <el-icon :size="20"><Menu /></el-icon>
          </button>

          <router-link to="/" class="brand">
            <span class="brand-badge">智聘</span>
            <span class="brand-title">AI 智能招聘</span>
          </router-link>

          <nav class="nav-links" aria-label="主导航">
            <router-link to="/" class="nav-link" :class="{ active: route.path === '/' }">
              职位广场
            </router-link>

            <!-- 学生端直达导航 -->
            <template v-if="auth.role === 'STUDENT'">
              <router-link to="/recommendations" class="nav-link" :class="{ active: route.path === '/recommendations' }">
                智能推荐
              </router-link>
              <router-link to="/resume-advice" class="nav-link" :class="{ active: route.path === '/resume-advice' }">
                简历优化
              </router-link>
              <router-link to="/resume-parse" class="nav-link" :class="{ active: route.path === '/resume-parse' }">
                AI 简历解析
              </router-link>
              <router-link to="/talent-profile" class="nav-link" :class="{ active: route.path === '/talent-profile' }">
                人才画像
              </router-link>
              <router-link to="/applications" class="nav-link" :class="{ active: route.path === '/applications' }">
                投递与收藏
              </router-link>
            </template>

            <!-- HR 端直达导航 -->
            <template v-if="auth.role === 'HR'">
              <router-link to="/hr-jobs" class="nav-link" :class="{ active: route.path === '/hr-jobs' }">
                HR 岗位
              </router-link>
              <router-link to="/hr-candidates" class="nav-link" :class="{ active: route.path === '/hr-candidates' }">
                候选人排序
              </router-link>
              <router-link to="/hr-applications" class="nav-link" :class="{ active: route.path === '/hr-applications' }">
                投递初筛
              </router-link>
            </template>

            <!-- 管理员精简导航（将学生/HR 预览收拢至角色视角下拉，避免导航拥挤） -->
            <template v-if="auth.role === 'ADMIN'">
              <router-link to="/admin" class="nav-link" :class="{ active: route.path === '/admin' }">
                管理后台
              </router-link>
              <router-link to="/hr-jobs" class="nav-link" :class="{ active: route.path === '/hr-jobs' }">
                岗位管理
              </router-link>
              <router-link to="/hr-applications" class="nav-link" :class="{ active: route.path === '/hr-applications' }">
                投递初筛
              </router-link>
              <el-dropdown @command="handleCommand" trigger="hover">
                <span class="nav-link nav-dropdown-trigger" :class="{ active: isAdminPreviewRoute }">
                  业务视角 <el-icon :size="12"><ArrowDown /></el-icon>
                </span>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item disabled>求职者视角</el-dropdown-item>
                    <el-dropdown-item command="recommend">智能岗位推荐</el-dropdown-item>
                    <el-dropdown-item command="advice">AI 简历优化</el-dropdown-item>
                    <el-dropdown-item command="parse">AI 简历解析</el-dropdown-item>
                    <el-dropdown-item command="profile">多维人才画像</el-dropdown-item>
                    <el-dropdown-item command="apps">投递与收藏</el-dropdown-item>
                    <el-dropdown-item divided disabled>企业招聘视角</el-dropdown-item>
                    <el-dropdown-item command="hr-cand">候选人检索与排序</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </template>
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
                  <el-dropdown-item v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'" command="recommend">AI 岗位推荐</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'" command="advice">简历完善建议</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'" command="parse">上传 / 解析简历</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'" command="profile">我的人才画像</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'" command="apps">我的投递与收藏</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'HR' || auth.role === 'ADMIN'" divided command="hr">HR 岗位工作台</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'HR' || auth.role === 'ADMIN'" command="hr-cand">候选人检索与排序</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'HR' || auth.role === 'ADMIN'" command="hr-apps">投递初筛与面试</el-dropdown-item>
                  <el-dropdown-item v-if="auth.role === 'ADMIN'" divided command="admin">平台管理后台</el-dropdown-item>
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

    <!-- 移动端侧边抽屉导航 -->
    <el-drawer
      v-model="mobileMenuOpen"
      direction="ltr"
      size="260px"
      title="智聘 AI 导航"
    >
      <div class="mobile-nav-list">
        <button
          v-for="item in mobileNavItems"
          :key="item.path"
          type="button"
          class="mobile-nav-item"
          :class="{ active: route.path === item.path }"
          @click="goMobile(item.path)"
        >
          {{ item.label }}
        </button>
        <el-divider v-if="auth.isLoggedIn" />
        <el-button v-if="auth.isLoggedIn" type="danger" plain style="width: 100%" @click="doLogout">
          退出登录
        </el-button>
        <el-button v-else type="primary" style="width: 100%" @click="goMobile('/login')">
          登录 / 注册
        </el-button>
      </div>
    </el-drawer>

    <main class="main-body">
      <router-view />
    </main>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const mobileMenuOpen = ref(false)

const roleLabel = computed(() => {
  if (auth.role === 'ADMIN') return '平台管理员'
  if (auth.role === 'HR') return '企业 HR'
  return '求职学生'
})

const roleTagType = computed(() => {
  if (auth.role === 'ADMIN') return 'danger'
  if (auth.role === 'HR') return 'warning'
  return 'success'
})

const isAdminPreviewRoute = computed(() =>
  ['/recommendations', '/resume-advice', '/resume-parse', '/talent-profile', '/applications', '/hr-candidates'].includes(route.path)
)

const mobileNavItems = computed(() => {
  const list = [{ path: '/', label: '职位广场' }]
  if (auth.role === 'STUDENT' || auth.role === 'ADMIN') {
    list.push(
      { path: '/recommendations', label: '智能推荐' },
      { path: '/resume-advice', label: '简历优化' },
      { path: '/resume-parse', label: 'AI 简历解析' },
      { path: '/talent-profile', label: '人才画像' },
      { path: '/applications', label: '投递与收藏' }
    )
  }
  if (auth.role === 'HR' || auth.role === 'ADMIN') {
    list.push(
      { path: '/hr-jobs', label: 'HR 岗位' },
      { path: '/hr-candidates', label: '候选人排序' },
      { path: '/hr-applications', label: '投递初筛' }
    )
  }
  if (auth.role === 'ADMIN') {
    list.push({ path: '/admin', label: '管理后台' })
  }
  return list
})

function goMobile(path) {
  mobileMenuOpen.value = false
  router.push(path)
}

async function doLogout() {
  mobileMenuOpen.value = false
  await auth.logout()
  router.push('/login')
}

async function handleCommand(cmd) {
  const routesMap = {
    recommend: '/recommendations',
    advice: '/resume-advice',
    parse: '/resume-parse',
    profile: '/talent-profile',
    apps: '/applications',
    hr: '/hr-jobs',
    'hr-cand': '/hr-candidates',
    'hr-apps': '/hr-applications',
    admin: '/admin'
  }
  if (cmd === 'logout') {
    await doLogout()
  } else if (routesMap[cmd]) {
    router.push(routesMap[cmd])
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
  gap: 12px;
}
.nav-left {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
}
.mobile-menu-btn {
  display: none;
  background: transparent;
  border: 1px solid rgba(255, 255, 255, 0.18);
  color: #fff;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  flex-shrink: 0;
}
.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  flex-shrink: 0;
  text-decoration: none;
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
  gap: 4px;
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
  padding: 7px 11px;
  border-radius: 8px;
  transition: all 0.2s;
  position: relative;
  white-space: nowrap;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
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
.mobile-nav-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.mobile-nav-item {
  width: 100%;
  text-align: left;
  padding: 10px 14px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-main);
  font-size: 14px;
  cursor: pointer;
}
.mobile-nav-item:hover {
  background: #f1f5f9;
}
.mobile-nav-item.active {
  background: var(--brand-primary-soft);
  color: var(--brand-primary-dark);
  font-weight: 600;
}

@media (max-width: 900px) {
  .nav-inner {
    padding: 0 12px;
  }
  .mobile-menu-btn {
    display: inline-flex;
  }
  .nav-links {
    display: none;
  }
  .role-chip {
    display: none;
  }
  .user-name {
    max-width: 72px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
}
</style>
