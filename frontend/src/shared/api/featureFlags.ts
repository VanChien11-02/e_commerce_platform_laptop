export type FeatureModule =
  | 'auth'
  | 'user'
  | 'catalog'
  | 'cart'
  | 'voucher'
  | 'checkout'
  | 'order'
  | 'review'
  | 'payment'
  | 'inventory'

/**
 * Quy ước bật API thật (VITE_REAL_MODULES):
 * - Mặc định toàn bộ module chạy bằng mockStore để TV2–TV5 xem và kiểm thử nghiệp vụ sớm.
 * - Khi bật API thật trong `.env.local` (vd: VITE_REAL_MODULES=auth,user,catalog,inventory),
 *   bật theo thứ tự phụ thuộc: auth + user -> catalog + inventory -> cart + voucher -> checkout + order + payment.
 * - Không ánh xạ ID chéo giữa PostgreSQL thật và mockStore.
 */
function parseRealModules(): Set<string> {
  const env = (import.meta as { env?: Record<string, string | undefined> }).env ?? {}
  if (env.VITE_USE_MOCK === 'false') {
    return new Set([
      'auth',
      'user',
      'catalog',
      'cart',
      'voucher',
      'checkout',
      'order',
      'review',
      'payment',
      'inventory',
    ])
  }
  const raw = env.VITE_REAL_MODULES ?? ''
  return new Set(
    raw
      .split(',')
      .map(s => s.trim().toLowerCase())
      .filter(Boolean),
  )
}

export function isModuleMockEnabled(module: FeatureModule): boolean {
  const realModules = parseRealModules()
  return !realModules.has(module)
}
