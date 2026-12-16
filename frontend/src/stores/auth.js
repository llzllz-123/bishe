import { defineStore } from 'pinia'
import http from '../api/request'

function readStoredUser() {
  try {
    const raw = localStorage.getItem('user')
    return raw ? JSON.parse(raw) : null
  } catch {
    localStorage.removeItem('user')
    return null
  }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    user: readStoredUser()
  }),
  getters: {
    isLoggedIn: (state) => !!state.token && !!state.user,
    role: (state) => state.user?.role || ''
  },
  actions: {
    setSession(data) {
      if (!data) return
      const nextToken = data.token || this.token
      this.token = nextToken
      const mergedUser = { ...(this.user || {}), ...data, token: nextToken }
      this.user = mergedUser
      if (nextToken) {
        localStorage.setItem('token', nextToken)
      }
      localStorage.setItem('user', JSON.stringify(mergedUser))
    },
    async login(payload) {
      const data = await http.post('/auth/login', payload)
      this.setSession(data)
      return data
    },
    async register(payload) {
      const data = await http.post('/auth/register', payload)
      this.setSession(data)
      return data
    },
    async verifySession() {
      if (!this.token) return false
      try {
        const profile = await http.get('/auth/me', { silentError: true })
        if (profile && profile.userId) {
          this.setSession(profile)
          return true
        }
      } catch {
        return false
      }
      return false
    },
    clearLocalSession() {
      this.token = ''
      this.user = null
      localStorage.removeItem('token')
      localStorage.removeItem('user')
    },
    async logout() {
      const currentToken = this.token
      this.clearLocalSession()
      if (currentToken) {
        try {
          await http.post(
            '/auth/logout',
            {},
            {
              silentError: true,
              headers: { Authorization: `Bearer ${currentToken}` }
            }
          )
        } catch {
          // Token may already be expired or revoked
        }
      }
    }
  }
})
