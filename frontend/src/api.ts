import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

interface Envelope<T> { code: number; message: string; data: T }
type RequestConfig = AxiosRequestConfig & { quiet?: boolean }

const client = axios.create({ baseURL: '/api', timeout: 15000, withCredentials: true })
client.interceptors.request.use(config => {
  config.headers.set('X-Requested-With', 'PicMind')
  return config
})
client.interceptors.response.use(response => response, error => {
  if (axios.isCancel(error)) return Promise.reject(error)
  const config = error.config as RequestConfig | undefined
  if (error.response?.status === 401 && config?.url !== '/auth/login') {
    window.dispatchEvent(new Event('picmind:unauthorized'))
  }
  if (!config?.quiet) {
    ElMessage.error(error.response?.data?.message || '连接失败，请检查服务是否启动')
  }
  return Promise.reject(error)
})

export async function request<T>(config: RequestConfig): Promise<T> {
  const response = await client.request<Envelope<T>>(config)
  if (response.data.code !== 0) {
    throw new Error(response.data.message)
  }
  return response.data.data
}
