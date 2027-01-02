import type { DiscountType, SaveVoucherPayload } from './types'

export interface VoucherFormValues {
  code: string
  discountType: DiscountType
  discountValue: string
  maxDiscount: string
  minOrderSubtotal: string
  usageLimit: string
  usageLimitPerUser: string
  startsAt: string
  endsAt: string
  active: boolean
}

export function toVietnamInput(iso: string): string {
  const instant = new Date(iso).getTime()
  return Number.isFinite(instant) ? new Date(instant + 7 * 3600000).toISOString().slice(0, 23) : ''
}

export function fromVietnamInput(value: string): string | null {
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d{1,3})?)?$/.test(value)) return null
  const normalized = value.length === 16 ? value + ':00.000' : value.length === 19 ? value + '.000' : value.padEnd(23, '0')
  const date = new Date(`${normalized}+07:00`)
  if (!Number.isFinite(date.getTime()) || toVietnamInput(date.toISOString()) !== normalized) return null
  return date.toISOString()
}

export function validateVoucherForm(values: VoucherFormValues, original?: { startsAt: string; endsAt: string }): {
  errors: Record<string, string>; payload?: SaveVoucherPayload
} {
  const errors: Record<string, string> = {}
  const code = values.code.trim().toUpperCase()
  if (!/^[A-Z0-9_-]{1,40}$/.test(code)) errors.code = 'Nhập 1–40 ký tự A–Z, số, gạch dưới hoặc gạch ngang.'
  const integer = (field: keyof VoucherFormValues, minimum: number, maximum = Number.MAX_SAFE_INTEGER, optional = false) => {
    const raw = String(values[field]).trim()
    if (!raw && optional) return null
    const n = Number(raw)
    if (!/^\d+$/.test(raw) || !Number.isSafeInteger(n) || n < minimum || n > maximum) {
      errors[field] = `Nhập số nguyên từ ${minimum.toLocaleString('vi-VN')} đến ${maximum.toLocaleString('vi-VN')}.`
    }
    return n
  }
  const discountValue = integer('discountValue', 1, values.discountType === 'PERCENTAGE' ? 100 : Number.MAX_SAFE_INTEGER)!
  const minOrderSubtotal = integer('minOrderSubtotal', 0)!
  const maxDiscount = values.discountType === 'PERCENTAGE' ? integer('maxDiscount', 1, Number.MAX_SAFE_INTEGER, true) : null
  const usageLimit = integer('usageLimit', 1, 2147483647, true)
  const usageLimitPerUser = integer('usageLimitPerUser', 1, 2147483647, true)
  // Giữ độ chính xác microsecond của PostgreSQL khi người dùng không sửa thời gian.
  const startsAt = original && values.startsAt === toVietnamInput(original.startsAt) ? original.startsAt : fromVietnamInput(values.startsAt)
  const endsAt = original && values.endsAt === toVietnamInput(original.endsAt) ? original.endsAt : fromVietnamInput(values.endsAt)
  const micros = (iso: string) => BigInt(Date.parse(iso)) * 1000n
    + BigInt((iso.match(/\.(\d+)(?:Z|[+-]\d{2}:\d{2})$/)?.[1] ?? '').padEnd(6, '0').slice(3, 6))
  if (!startsAt) errors.startsAt = 'Nhập thời gian bắt đầu hợp lệ.'
  if (!endsAt) errors.endsAt = 'Nhập thời gian kết thúc hợp lệ.'
  else if (startsAt && micros(endsAt) <= micros(startsAt)) errors.endsAt = 'Thời gian kết thúc phải sau thời gian bắt đầu.'
  if (Object.keys(errors).length || !startsAt || !endsAt) return { errors }
  return { errors, payload: { code, discountType: values.discountType, discountValue, maxDiscount,
    minOrderSubtotal, usageLimit, usageLimitPerUser, startsAt, endsAt, active: values.active } }
}
