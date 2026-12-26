export const fullNameRule = {
  required: 'Vui lòng nhập họ tên.',
  validate: (value: string) => Boolean(value.trim()) || 'Vui lòng nhập họ tên.',
}

export const phoneRule = {
  required: 'Vui lòng nhập số điện thoại.',
  pattern: { value: /^[0-9]{9,20}$/, message: 'Số điện thoại cần có 9–20 chữ số.' },
}
