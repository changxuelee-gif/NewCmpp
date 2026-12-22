import { defineStore } from 'pinia'
import { loginApi, getUserInfoApi, logoutApi } from '@/api/auth'

// 当前登录用户信息 (licx 2026-12)
export interface UserInfo {
  userId: number
  username: string
  cnName: string
  avatar?: string
  nodeId?: number
  roles: string[]
  permissions: string[]
  /** 最宽数据范围 1全部/2本节点/3本人(阶段9b-6b-2) */
  dataScope?: number
}

interface UserState {
  token: string
  userInfo: UserInfo | null
}

export const useUserStore = defineStore('user', {
  state: (): UserState => ({
    token: localStorage.getItem('cmpp_token') || '',
    userInfo: null
  }),
  getters: {
    isLogin: (state) => !!state.token,
    roles: (state) => state.userInfo?.roles || [],
    permissions: (state) => state.userInfo?.permissions || []
  },
  actions: {
    async login(username: string, password: string, captchaKey: string, captchaCode: string) {
      const res = await loginApi({ username, password, captchaKey, captchaCode })
      this.token = res.data.tokenValue
      localStorage.setItem('cmpp_token', this.token)
      await this.fetchUserInfo()
    },
    async fetchUserInfo() {
      const res = await getUserInfoApi()
      this.userInfo = res.data
      return res.data
    },
    async logout() {
      try {
        await logoutApi()
      } catch {
        // 即使后端退出失败也清理本地会话
      }
      this.clear()
    },
    clear() {
      this.token = ''
      this.userInfo = null
      localStorage.removeItem('cmpp_token')
    }
  }
})
