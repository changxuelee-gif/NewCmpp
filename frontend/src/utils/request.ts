import axios, { type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

// CMPP 统一 Axios 封装 (licx 2026-12)
// 后端统一响应体: { code:0 成功, message, data }; 401/10001 跳登录。
const service: AxiosInstance = axios.create({
  baseURL: '/api/v1',
  timeout: 15000
})

// 请求拦截: 附带 Sa-Token
service.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = localStorage.getItem('cmpp_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  // 阶段9b-6 节点上下文: 节点切换器写入 localStorage, 随请求携带 X-Node-Id
  // (后端 NodeContextInterceptor 解析到 NodeContextHolder; 0=全部节点时不发送, 业务不过滤)
  const currentNode = localStorage.getItem('cmpp_current_node')
  if (currentNode && currentNode !== '0') {
    config.headers['X-Node-Id'] = currentNode
  }
  return config
})

// 响应拦截: 解包 Result, 统一错误提示
service.interceptors.response.use(
  (response) => {
    // 文件流直接返回
    if (response.config.responseType === 'blob') {
      return response
    }
    const res = response.data
    if (res.code === 0) {
      return res
    }
    // 业务错误: 把后端 data(如表单字段级校验错误列表)挂到 error.bizData, 供页面结构化展示
    const bizError: any = new Error(res.message || '请求失败')
    bizError.bizData = res.data
    ElMessage.error(res.message || '请求失败')
    return Promise.reject(bizError)
  },
  (error) => {
    const status = error?.response?.status
    const data = error?.response?.data
    if (status === 401 || data?.code === 10001) {
      localStorage.removeItem('cmpp_token')
      ElMessage.error('登录已过期, 请重新登录')
      // 避免与 router 循环依赖, 直接跳转
      window.location.href = '/login'
    } else {
      ElMessage.error(data?.message || error.message || '网络异常, 请稍后重试')
    }
    return Promise.reject(error)
  }
)

export default service
