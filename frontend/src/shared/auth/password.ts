export const passwordRule = 'Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8 sau khi bỏ khoảng trắng hai đầu.'

function fitsBCrypt(value: string) {
  return new TextEncoder().encode(value).length <= 72
}

export function validateNewPassword(value: string): true | string {
  const trimmed = value.trim()
  return (Array.from(trimmed).length >= 8 && fitsBCrypt(trimmed)) || passwordRule
}

export function matchesDemoPassword(input: string, saved: string) {
  return (fitsBCrypt(input.trim()) && input.trim() === saved) || (fitsBCrypt(input) && input === saved)
}
