import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { session } from '../../shared/auth/session'
import { mockStore } from '../../shared/mock/mockStore'
import { demoProfile } from '../user/api'
import type { LoginPayload, RegisterPayload } from './types'

function requireRealAuth() {
  if (isModuleMockEnabled('auth')) throw new Error('Đặt lại mật khẩu chỉ dùng được với API thật.')
}

export async function forgotPassword(email: string) {
  requireRealAuth()
  await session.recover('forgot-password', { email: email.trim() })
}

export async function verifyOtp(email: string, otp: string): Promise<string> {
  requireRealAuth()
  const response = await session.recover('verify-otp', { email, otp })
  const id = response.headers['x-reset-request']
  if (typeof id !== 'string' || !id) throw new Error('Không nhận được mã yêu cầu. Vui lòng thử lại.')
  return id
}

export async function resetPassword(requestId: string, newPassword: string) {
  requireRealAuth()
  await session.recover('reset-password', { newPassword: newPassword.trim() }, requestId)
}

export async function loginRequest({ email, password }: LoginPayload) {
  return isModuleMockEnabled('auth')
    ? demoProfile(mockStore.login(email, password))
    : session.signIn('login', { email: email.trim(), password })
}

export async function registerRequest(input: Omit<RegisterPayload, 'confirmPassword'>) {
  const payload = {
    fullName: input.fullName.trim(),
    email: input.email.trim(),
    phone: input.phone.trim(),
    address: input.address?.trim(),
    password: input.password.trim(),
  }
  return isModuleMockEnabled('auth')
    ? demoProfile(mockStore.register(payload))
    : session.signIn('register', payload)
}
