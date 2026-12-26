import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { session } from '../../shared/auth/session'
import { mockStore } from '../../shared/mock/mockStore'
import { demoProfile } from '../user/api'
import type { LoginPayload, RegisterPayload } from './types'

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
