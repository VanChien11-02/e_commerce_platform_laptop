import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { User } from '../../shared/mock/types'
import type { AdminUser, UpdateProfilePayload, UserPage, UserProfile, UserSearch } from './types'

export function demoProfile({ id, email, fullName, phone, address, role, createdAt }: User): UserProfile {
  return { id, email, fullName, phone, address, role, createdAt }
}

function demoAdminUser(user: User): AdminUser {
  return { ...demoProfile(user), deletedAt: user.deletedAt }
}

export async function getMyProfile(): Promise<UserProfile> {
  return (await httpClient.get<UserProfile>('/users/me')).data
}

export async function updateMyProfile(userId: number, input: UpdateProfilePayload): Promise<UserProfile> {
  if (isModuleMockEnabled('user')) return demoProfile(mockStore.updateProfile(userId, input))
  const { data } = await httpClient.put<UserProfile>('/users/me', {
    fullName: input.fullName.trim(), phone: input.phone.trim(), address: input.address.trim() || null,
  })
  return data
}

export async function changeMyPassword(userId: number, currentPassword: string, newPassword: string) {
  if (isModuleMockEnabled('user')) return mockStore.changePassword(userId, currentPassword, newPassword)
  await httpClient.put('/users/me/password', { currentPassword, newPassword: newPassword.trim() })
}

export async function listAdminUsers(params: UserSearch): Promise<UserPage> {
  if (!isModuleMockEnabled('user')) return (await httpClient.get<UserPage>('/admin/users', { params })).data
  const { page, size, status } = params
  const query = params.q.trim().toLowerCase()
  const users = mockStore.getState().users
    .filter(u => status === 'ALL' || (u.deletedAt ? 'DELETED' : 'ACTIVE') === status)
    .filter(u => [u.fullName, u.email].some(value => value.toLowerCase().includes(query)))
    .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt) || b.id - a.id)
  return {
    page, size, totalElements: users.length, totalPages: Math.ceil(users.length / size),
    items: users.slice(page * size, (page + 1) * size).map(demoAdminUser),
  }
}

export async function getAdminUser(id: number): Promise<AdminUser> {
  if (!isModuleMockEnabled('user')) return (await httpClient.get<AdminUser>(`/admin/users/${id}`)).data
  const user = mockStore.getState().users.find(u => u.id === id)
  if (!user) throw new Error('Không tìm thấy tài khoản.')
  return demoAdminUser(user)
}

export async function setUserDeleted(adminId: number, id: number, deleted: boolean) {
  if (isModuleMockEnabled('user')) return mockStore.setUserDeleted(adminId, id, deleted)
  if (deleted) await httpClient.delete(`/admin/users/${id}`)
  else await httpClient.post(`/admin/users/${id}/restore`)
}
