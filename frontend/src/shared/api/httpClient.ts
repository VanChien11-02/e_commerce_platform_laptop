import axios, { AxiosError } from 'axios'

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

let authToken: string | null = null

export function setAuthToken(token: string | null): void {
  authToken = token
}

export function getAuthToken(): string | null {
  return authToken
}

export const httpClient = axios.create({
  baseURL: '/api/v1',
  timeout: 10000,
  headers: { Accept: 'application/json' },
})

httpClient.interceptors.request.use(config => {
  if (authToken) {
    config.headers.Authorization = `Bearer ${authToken}`
  }
  return config
})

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
      message: data?.message ?? err.message ?? 'Không thể kết nối máy chủ API.',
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
