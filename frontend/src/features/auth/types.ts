import type { UserProfile } from '../user/types'

export interface AuthResponse {
  user: UserProfile
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
}

export interface LoginPayload {
  email: string
  password: string
}

export interface RegisterPayload {
  email: string
  password: string
  confirmPassword: string
  fullName: string
  phone: string
  address?: string
}
