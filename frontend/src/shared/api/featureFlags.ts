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
 * - Các trang hiện đọc dữ liệu đồng bộ từ mockStore (reactive qua useStoreVersion) để demo tức thời,
 *   còn các thao tác ghi đã tách sẵn qua `features/<module>/api.ts`. Khi TV2–TV5 bật API thật cho một
 *   module (`VITE_REAL_MODULES=...`), chuyển thêm các lời gọi đọc trong trang đó sang `useQuery` gọi hàm
 *   tương ứng trong `features/<module>/api.ts`.
 * - Bật API thật theo thứ tự phụ thuộc: auth + user -> catalog + inventory -> cart + voucher -> checkout + order + payment.
 * - Không ánh xạ ID chéo giữa PostgreSQL thật và mockStore.
 */
function parseRealModules(): Set<string> {
  const env = import.meta.env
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
  const raw: string = env.VITE_REAL_MODULES ?? ''
  return new Set(
    raw
      .split(',')
      .map(s => s.trim().toLowerCase())
      .filter(Boolean),
  )
}

export function isModuleMockEnabled(module: FeatureModule): boolean {
  const realModules = parseRealModules()
  if (module === 'auth' || module === 'user') return !realModules.has('auth') && !realModules.has('user')
  return !realModules.has(module)
}
