import { configuredModules } from '../api/featureFlags'

export type AccessFeature = 'users' | 'orders' | 'orderReview' | 'productReviews' | 'adminReviews'
  | 'payment' | 'cart' | 'checkout' | 'productsAdmin' | 'inventory' | 'voucher' | 'dashboard' | 'maintenance'

export function canOpen(
  feature: AccessFeature,
  modules: ReadonlySet<string> = configuredModules(import.meta.env.VITE_REAL_MODULES, import.meta.env.VITE_USE_MOCK),
): boolean {
  if (modules.size === 0) return true
  if (!modules.has('auth') || !modules.has('user')) return false

  switch (feature) {
    case 'users': return true
    case 'orders': return modules.has('order')
    case 'orderReview': return modules.has('order') && modules.has('review')
    case 'productReviews': return modules.has('catalog') && modules.has('review')
    case 'adminReviews': return modules.has('review')
    case 'productsAdmin': return modules.has('catalog') && modules.has('inventory')
    case 'inventory': return modules.has('catalog') && modules.has('inventory')
    case 'cart': return modules.has('cart')
    case 'voucher': return modules.has('voucher')
    case 'checkout': return ['cart','voucher','checkout','order'].every(module=>modules.has(module))
    case 'payment': return modules.has('order') && modules.has('payment')
    case 'dashboard': return modules.has('order') && modules.has('inventory') && modules.has('payment')
    case 'maintenance': return modules.has('checkout')
    default: return false
  }
}

export const adminFeature: Partial<Record<string, AccessFeature>> = {
  '/admin': 'dashboard',
  '/admin/users': 'users',
  '/admin/orders': 'orders',
  '/admin/payments': 'payment',
  '/admin/products': 'productsAdmin',
  '/admin/inventory': 'inventory',
  '/admin/suppliers': 'inventory',
  '/admin/vouchers': 'voucher',
  '/admin/reviews': 'adminReviews',
  '/admin/maintenance': 'maintenance',
}

export function adminPageEnabled(path: string): boolean {
  const feature = adminFeature[path]
  return !!feature && canOpen(feature)
}
