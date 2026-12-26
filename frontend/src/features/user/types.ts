export type UserRole = 'CUSTOMER' | 'ADMIN'

export interface UserProfile {
  id: number
  email: string
  fullName: string
  phone: string | null
  address: string | null
  role: UserRole
  createdAt: string
}

export interface AdminUser extends UserProfile {
  deletedAt: string | null
}

export type UserStatus = 'ACTIVE' | 'DELETED' | 'ALL'

export interface UserSearch {
  q: string
  status: UserStatus
  page: number
  size: number
}

export interface UserPage {
  items: AdminUser[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface UpdateProfilePayload {
  fullName: string
  phone: string
  address: string
}

export interface ChangePasswordPayload {
  currentPassword: string
  newPassword: string
  confirmPassword: string
}
