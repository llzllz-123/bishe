import { defineStore } from 'pinia'
import http from '../api/request'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    user: JSON.parse(localStorage.getItem('user') || 'null')
  }),
  getters: {
    isLoggedIn: (state) => !!state.token && !!state.user,
    role: (state) => state.user?.role || ''
  },
  actions: {
    setSession(data) {
      this.token = data.token
      this.user = data
      localStorage.setItem('token', data.token)
      localStorage.setItem('user', JSON.stringify(data))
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
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('token')
      localStorage.removeItem('user')
    }
  }
})
