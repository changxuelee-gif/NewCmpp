import request from '@/utils/request'

// 认证相关接口 (licx 2026-12)
export interface LoginPayload {
  username: string
  password: string
  captchaKey?: string
  captchaCode?: string
}

export const loginApi = (data: LoginPayload) => request.post('/auth/login', data)

export const logoutApi = () => request.post('/auth/logout')

export const getUserInfoApi = () => request.get('/auth/userinfo')

export const getCaptchaApi = () => request.get('/auth/captcha')

// 当前登录用户修改自己的密码(校验原密码)
export const changePasswordApi = (data: { oldPassword: string; newPassword: string }) =>
  request.put('/auth/password', data)
