export function formatVnd(amount: number): string {
  return `${Math.round(amount).toLocaleString('vi-VN')} đ`
}

export function formatSsd(gb: number): string {
  if (gb >= 1024 && gb % 1024 === 0) {
    return `${gb / 1024} TB`
  }
  return `${gb} GB`
}

export function formatDateVN(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh',
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  }).format(date)
}

export function formatDateTimeVN(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh',
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date)
}

export function formatTimeVN(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date)
}

export function computeWarrantyStatus(
  deliveredAt: string,
  months: number,
  now: Date,
): { expiresAt: string; active: boolean } {
  const delivered = new Date(deliveredAt)
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(delivered)
  const year = Number(parts.find(p => p.type === 'year')?.value ?? delivered.getUTCFullYear())
  const month = Number(parts.find(p => p.type === 'month')?.value ?? delivered.getUTCMonth() + 1)
  const day = Number(parts.find(p => p.type === 'day')?.value ?? delivered.getUTCDate())

  const totalMonths = year * 12 + (month - 1) + months
  const targetYear = Math.floor(totalMonths / 12)
  const targetMonthIndex = totalMonths % 12 // 0..11
  const lastDayOfTargetMonth = new Date(Date.UTC(targetYear, targetMonthIndex + 1, 0)).getUTCDate()
  const clampedDay = Math.min(day, lastDayOfTargetMonth)

  const mm = String(targetMonthIndex + 1).padStart(2, '0')
  const dd = String(clampedDay).padStart(2, '0')
  const endOfExpDay = new Date(`${targetYear}-${mm}-${dd}T23:59:59+07:00`)

  return {
    expiresAt: endOfExpDay.toISOString(),
    active: now.getTime() <= endOfExpDay.getTime(),
  }
}

export function effectiveVariantPrice(listPrice: number, salePrice: number | null): number {
  return salePrice !== null && salePrice > 0 ? salePrice : listPrice
}
