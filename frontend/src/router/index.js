import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/LoginView.vue')
  },
  {
    path: '/',
    component: () => import('../components/MainLayout.vue'),
    children: [
      {
        path: '',
        name: 'Jobs',
        component: () => import('../views/JobPlazaView.vue')
      },
      {
        path: 'resume-parse',
        name: 'ResumeParse',
        meta: { requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/ResumeParseView.vue')
      },
      {
        path: 'talent-profile',
        name: 'TalentProfile',
        meta: { requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/TalentProfileView.vue')
      },
      {
        path: 'recommendations',
        name: 'Recommendations',
        meta: { requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/RecommendationsView.vue')
      },
      {
        path: 'resume-advice',
        name: 'ResumeAdvice',
        meta: { requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/ResumeAdviceView.vue')
      },
      {
        path: 'applications',
        name: 'StudentApplications',
        meta: { requiresAuth: true, roles: ['STUDENT', 'ADMIN'] },
        component: () => import('../views/StudentApplicationsView.vue')
      },
      {
        path: 'hr-jobs',
        name: 'HrJobs',
        meta: { requiresAuth: true, roles: ['HR', 'ADMIN'] },
        component: () => import('../views/HrJobsView.vue')
      },
      {
        path: 'hr-candidates',
        name: 'HrCandidates',
        meta: { requiresAuth: true, roles: ['HR', 'ADMIN'] },
        component: () => import('../views/HrCandidatesView.vue')
      },
      {
        path: 'hr-applications',
        name: 'HrApplications',
        meta: { requiresAuth: true, roles: ['HR', 'ADMIN'] },
        component: () => import('../views/HrApplicationsView.vue')
      },
      {
        path: 'admin',
        name: 'Admin',
        meta: { requiresAuth: true, roles: ['ADMIN'] },
        component: () => import('../views/AdminView.vue')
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
    return { path: '/' }
  }
  return true
})

export default router
