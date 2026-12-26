import { afterEach, expect, it, vi } from 'vitest'
import { mockStore } from '../../shared/mock/mockStore'
import { httpClient } from '../../shared/api/httpClient'
import { session } from '../../shared/auth/session'
import { loginRequest, registerRequest } from '../auth/api'
import { listAdminUsers, getAdminUser, setUserDeleted, updateMyProfile, changeMyPassword } from './api'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

it('filters demo accounts before pagination and keeps credentials outside DTOs', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', '')
  mockStore.reset()
  await setUserDeleted(3, 2, true)
  const options = { q: ' DEMO.VN ', page: 0, size: 1 }
  const first = await listAdminUsers({ ...options, status: 'ALL' })
  expect(first).toMatchObject({ totalPages: 2, totalElements: 2 })
  const deleted = await listAdminUsers({ ...options, status: 'DELETED' })
  expect(deleted.items.map(u => u.id)).toEqual([2])
  expect(deleted.items[0]).not.toHaveProperty('password')
  expect((await getAdminUser(2)).deletedAt).toBeTruthy()
  await setUserDeleted(3, 2, false)
  expect((await getAdminUser(2)).deletedAt).toBeNull()
})

it('uses the server filters, detail and state endpoints without leaking the admin id or masking a 503', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user')
  const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: {} } as never)
  const unavailable = new Error('ACCOUNT_CHECK_UNAVAILABLE')
  const remove = vi.spyOn(httpClient, 'delete').mockRejectedValue(unavailable)
  const restore = vi.spyOn(httpClient, 'post').mockResolvedValue({} as never)
  const params = { q: 'An', page: 3, size: 10, status: 'DELETED' as const }
  await listAdminUsers(params)
  await getAdminUser(7)
  await expect(setUserDeleted(3, 7, true)).rejects.toBe(unavailable)
  await setUserDeleted(3, 7, false)
  expect(get).toHaveBeenCalledWith('/admin/users', { params })
  expect(get).toHaveBeenCalledWith('/admin/users/7')
  expect(remove).toHaveBeenCalledWith('/admin/users/7')
  expect(restore).toHaveBeenCalledWith('/admin/users/7/restore')
})

it.each(['user', 'auth', 'auth,user'])('pairs real auth and user for %s and trims only new passwords on the wire', async flag => {
  vi.stubEnv('VITE_REAL_MODULES', flag)
  const signIn = vi.spyOn(session, 'signIn').mockResolvedValue({} as never)
  const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: {} } as never)
  const password = ' abc  defg '
  const email = 'fixture@example.org'
  await loginRequest({ email, password })
  await registerRequest({ email, password, fullName: 'An', phone: '012345678' })
  expect(signIn).toHaveBeenCalledWith('login', { email, password })
  expect(signIn).toHaveBeenCalledWith('register', expect.objectContaining({ password: password.trim() }))
  await changeMyPassword(1, password, password)
  await updateMyProfile(1, { fullName: ' An ', phone: '012345678', address: '  ' })
  expect(put).toHaveBeenCalledWith('/users/me/password', { currentPassword: password, newPassword: password.trim() })
  expect(put).toHaveBeenCalledWith('/users/me', { fullName: 'An', phone: '012345678', address: null })
})
