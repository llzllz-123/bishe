import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'

const routes = [
  {
    path: '/login',
    name: 'Login',
    meta: { title: '登录与注册' },
    component: () => import('../views/LoginView.vue')
  },
  {
    path: '/',
    component: () => import('../components/MainLayout.vue'),
    children: [
      {
        path: '',
        name: 'Jobs',
        meta: { title: '全行业职位广场' },
        component: () => import('../views/JobPlazaView.vue')
      },
      {
        path: 'resume-parse',
        name: 'ResumeParse',
        meta: { title: 'AI 简历解析', requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/ResumeParseView.vue')
      },
      {
        path: 'talent-profile',
        name: 'TalentProfile',
        meta: { title: '多维人才画像', requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/TalentProfileView.vue')
      },
      {
        path: 'recommendations',
        name: 'Recommendations',
        meta: { title: '智能岗位推荐', requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/RecommendationsView.vue')
      },
      {
        path: 'resume-advice',
        name: 'ResumeAdvice',
        meta: { title: 'AI 简历优化建议', requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/ResumeAdviceView.vue')
      },
      {
        path: 'applications',
        name: 'StudentApplications',
        meta: { title: '我的投递与收藏', requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/StudentApplicationsView.vue')
      },
      {
        path: 'hr-jobs',
        name: 'HrJobs',
        meta: { title: 'HR 岗位工作台', requiresAuth: true, roles: ['HR', 'ADMIN'] },
        component: () => import('../views/HrJobsView.vue')
      },
      {
        path: 'hr-candidates',
        name: 'HrCandidates',
        meta: { title: '候选人检索与排序', requiresAuth: true, roles: ['HR', 'ADMIN'] },
        component: () => import('../views/HrCandidatesView.vue')
      },
      {
        path: 'hr-applications',
        name: 'HrApplications',
        meta: { title: '投递初筛与面试管理', requiresAuth: true, roles: ['HR', 'ADMIN'] },
        component: () => import('../views/HrApplicationsView.vue')
      },
      {
        path: 'admin',
        name: 'Admin',
        meta: { title: '平台治理与评测后台', requiresAuth: true, roles: ['ADMIN'] },
        component: () => import('../views/AdminView.vue')
      },
      {
        path: ':pathMatch(.*)*',
        name: 'NotFound',
        meta: { title: '页面未找到' },
        component: () => import('../views/NotFoundView.vue')
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.meta.roles && auth.isLoggedIn && !to.meta.roles.includes(auth.role)) {
    ElMessage.warning('当前账号角色暂无该页面访问权限')
    return { path: '/' }
  }
  return true
})

router.afterEach((to) => {
  const pageTitle = to.meta?.title
  document.title = pageTitle
    ? `${pageTitle} · 智聘AI`
    : '智聘AI · 智能简历分析与岗位推荐系统'
})

export default router
