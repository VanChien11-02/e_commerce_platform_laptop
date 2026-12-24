import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { User } from '../../shared/mock/types'
import type { UpdateProfilePayload } from './types'

export async function updateMyProfile(userId: number, payload: UpdateProfilePayload): Promise<User> {
  if (isModuleMockEnabled('user')) {
    return mockStore.updateProfile(userId, payload)
  }
  const res = await httpClient.put<User>('/users/me', payload)
  return res.data
}

export async function changeMyPassword(userId: number, currentPassword: string, newPassword: string): Promise<void> {
  if (isModuleMockEnabled('user')) {
    mockStore.changePassword(userId, currentPassword, newPassword)
    return
  }
  await httpClient.put('/users/me/password', { currentPassword, newPassword })
}

export async function listAdminUsers(): Promise<User[]> {
  if (isModuleMockEnabled('user')) {
    return [...mockStore.getState().users]
  }
  const res = await httpClient.get<User[]>('/admin/users')
  return res.data
}

export async function toggleAdminUserActive(adminId: number, targetUserId: number): Promise<User> {
  if (isModuleMockEnabled('user')) {
    return mockStore.toggleUserActive(adminId, targetUserId)
  }
  const res = await httpClient.patch<User>(`/admin/users/${targetUserId}/active`)
  return res.data
}
