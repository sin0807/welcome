import { defineStore } from 'pinia'
import { loginApi, registerApi } from '../api/auth'

const TOKEN_KEY = 'demo_token'
const USER_KEY = 'demo_user'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    user: JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  }),
  getters: {
    isLoggedIn: (s) => !!s.token,
    role: (s) => s.user?.role || '',
    isVip: (s) => s.user?.role === 'VIP',
    moderationStatus: (s) => s.user?.moderationStatus || ''
  },
  actions: {
    setSession(token, user) {
      this.token = token
      this.user = user
      localStorage.setItem(TOKEN_KEY, token)
      localStorage.setItem(USER_KEY, JSON.stringify(user))
    },
    clearSession() {
      this.token = ''
      this.user = null
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
    },
    async login(username, password) {
      const data = await loginApi(username, password)
      this.setSession(data.token, data.user)
      return data
    },
    async register(username, password) {
      const data = await registerApi(username, password)
      this.setSession(data.token, data.user)
      return data
    },
    logout() {
      this.clearSession()
      // 清完本地会话后由调用方负责跳转
    }
  }
})
