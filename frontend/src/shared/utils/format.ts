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
  const exp = new Date(delivered.getTime())
  exp.setMonth(exp.getMonth() + months)
  // Valid through the end of the expiration day in Asia/Ho_Chi_Minh
  const endOfExpDay = new Date(
    `${exp.getUTCFullYear()}-${String(exp.getUTCMonth() + 1).padStart(2, '0')}-${String(exp.getUTCDate()).padStart(2, '0')}T23:59:59+07:00`,
  )
  return {
    expiresAt: endOfExpDay.toISOString(),
    active: now.getTime() <= endOfExpDay.getTime(),
  }
}

export function effectiveVariantPrice(listPrice: number, salePrice: number | null): number {
  return salePrice !== null && salePrice > 0 ? salePrice : listPrice
}
