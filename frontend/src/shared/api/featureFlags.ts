const allModules = [
  'auth', 'user', 'catalog', 'cart', 'voucher', 'checkout', 'order', 'review', 'payment', 'inventory',
] as const

export type FeatureModule = (typeof allModules)[number]

export function configuredModules(raw: string | undefined, legacy?: string): Set<string> {
  if (legacy === 'false') return new Set(allModules)
  if (raw?.trim() === '') return new Set()

  // Mọi API thật đều cần danh tính thật, kể cả khi chỉ cấu hình order.
  const selected = new Set(raw?.toLowerCase().split(',').map(name => name.trim()))
  return new Set(['auth', 'user', ...allModules.filter(module => selected.has(module))])
}

export function isModuleMockEnabled(module: FeatureModule): boolean {
  const env = import.meta.env
  return !configuredModules(env.VITE_REAL_MODULES, env.VITE_USE_MOCK).has(module)
}
