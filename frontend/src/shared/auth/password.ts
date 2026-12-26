export const passwordRule = 'Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8.'

export function validateNewPassword(value: string): true | string {
  return (Array.from(value).length >= 8 && new TextEncoder().encode(value).length <= 72) || passwordRule
}
