import { AxiosError, type AxiosRequestConfig } from 'axios'
import { session } from '../auth/session'

export interface ApiError {
  status: number
  code: string
  message: string
  fieldErrors?: Record<string, string>
}

export class AppApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors?: Record<string, string>

  constructor(error: ApiError) {
    super(error.message)
    this.name = 'AppApiError'
    this.status = error.status
    this.code = error.code
    this.fieldErrors = error.fieldErrors
  }
}

function write(method: string) {
  return <T>(url: string, data?: unknown, config?: AxiosRequestConfig) =>
    session.request<T>({ ...config, method, url, data })
}

export const httpClient = {
  get: <T>(url: string, config?: AxiosRequestConfig) => session.request<T>({ ...config, method: 'get', url }),
  delete: <T>(url: string, config?: AxiosRequestConfig) => session.request<T>({ ...config, method: 'delete', url }),
  post: write('post'),
  put: write('put'),
  patch: write('patch'),
}

export function normalizeApiError(err: unknown): ApiError {
  if (err instanceof AppApiError) {
    return {
      status: err.status,
      code: err.code,
      message: err.message,
      fieldErrors: err.fieldErrors,
    }
  }
  if (err instanceof AxiosError) {
    const status = err.response?.status ?? 0
    const data = err.response?.data as Partial<ApiError> | undefined
    return {
      status,
      code: data?.code ?? (status ? `HTTP_${status}` : 'NETWORK_ERROR'),
      message: data?.message ?? (status ? 'Máy chủ trả về lỗi ' + status + '.' : 'Không thể kết nối máy chủ API.'),
      fieldErrors: data?.fieldErrors,
    }
  }
  if (err instanceof Error) {
    return {
      status: 400,
      code: 'BUSINESS_ERROR',
      message: err.message,
    }
  }
  return {
    status: 500,
    code: 'UNKNOWN_ERROR',
    message: 'Đã xảy ra lỗi không xác định.',
  }
}
