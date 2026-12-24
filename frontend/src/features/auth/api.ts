import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { User } from '../../shared/mock/types'
import type { LoginPayload, RegisterPayload } from './types'

export async function loginRequest(payload: LoginPayload): Promise<User> {
  if (isModuleMockEnabled('auth')) {
    return mockStore.login(payload.email, payload.password)
  }
  // TV1 cập nhật DTO trả về khi nối backend /api/v1/auth/login
  const res = await httpClient.post<{ user: User }>('/auth/login', payload)
  return res.data.user
}

export async function registerRequest(payload: Omit<RegisterPayload, 'confirmPassword'>): Promise<User> {
  if (isModuleMockEnabled('auth')) {
    return mockStore.register(payload)
  }
  const res = await httpClient.post<{ user: User }>('/auth/register', payload)
  return res.data.user
}
