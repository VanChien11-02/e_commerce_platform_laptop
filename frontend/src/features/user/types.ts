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
