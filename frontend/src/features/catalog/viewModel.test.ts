import { afterEach, describe, expect, it, vi } from 'vitest'
import { AppApiError } from '../../shared/api/httpClient'
import type { ProductImageDto, PublicVariantItem } from './types'
import {
  INT32_MAX,
  buildProductImagesForSave,
  canCustomerShop,
  catalogQueryKeys,
  formatApiError,
  formatCpuLabel,
  formatWeightGrams,
  getCoverImage,
  isSafeImageUrl,
  isStaleRequest,
  parseOptionalPositiveInt,
  parseOptionalWeightKgToGrams,
  parsePositiveIntQueryParam,
  parseRequiredInt,
  resolveSelectedSku,
  slugifyProductName,
} from './viewModel'

afterEach(() => {
  vi.unstubAllEnvs()
})

describe('numeric parsers', () => {
  it('accepts valid weight kg strings with dot or comma and returns exact grams', () => {
    expect(parseOptionalWeightKgToGrams('')).toEqual({ ok: true, value: null })
    expect(parseOptionalWeightKgToGrams('   ')).toEqual({ ok: true, value: null })
    expect(parseOptionalWeightKgToGrams('1.5')).toEqual({ ok: true, value: 1500 })
    expect(parseOptionalWeightKgToGrams('1,5')).toEqual({ ok: true, value: 1500 })
    expect(parseOptionalWeightKgToGrams('1.455')).toEqual({ ok: true, value: 1455 })
    expect(parseOptionalWeightKgToGrams('2')).toEqual({ ok: true, value: 2000 })
  })

  it.each(['0', '0.0', '-1', 'NaN', '1e-3', '0.0004', '1.4556', '1,2,3', 'abc', '2147484'])(
    'rejects invalid weight kg without rounding: %j',
    raw => {
      const result = parseOptionalWeightKgToGrams(raw)
      expect(result.ok).toBe(false)
    },
  )

  it('handles optional salePrice and explains digit-only requirement', () => {
    expect(parseOptionalPositiveInt('', 'Giá khuyến mãi', { max: Number.MAX_SAFE_INTEGER })).toEqual({
      ok: true,
      value: null,
    })
    expect(parseOptionalPositiveInt('15900000', 'Giá khuyến mãi', { max: Number.MAX_SAFE_INTEGER })).toEqual({
      ok: true,
      value: 15_900_000,
    })
    for (const bad of ['0', '-100', '15000000.5', '15.000.000', '1e6', '0x10', 'NaN']) {
      const res = parseOptionalPositiveInt(bad, 'Giá khuyến mãi', { max: Number.MAX_SAFE_INTEGER })
      expect(res.ok).toBe(false)
      if (!res.ok) expect(res.error).toContain('chỉ nhập chữ số')
    }
  })

  it('validates required int32 fields strictly', () => {
    expect(parseRequiredInt('12', 'Bảo hành', { min: 1 })).toEqual({ ok: true, value: 12 })
    expect(parseRequiredInt(String(INT32_MAX), 'Bảo hành', { min: 1 })).toEqual({ ok: true, value: INT32_MAX })
    expect(parseRequiredInt('2147483648', 'Bảo hành', { min: 1 }).ok).toBe(false)
    expect(parseRequiredInt('1e3', 'Bảo hành', { min: 1 }).ok).toBe(false)
  })

  it('parses positive integer query params and drops garbage or > INT32_MAX', () => {
    expect(parsePositiveIntQueryParam('32')).toBe(32)
    expect(parsePositiveIntQueryParam(String(INT32_MAX))).toBe(INT32_MAX)
    expect(parsePositiveIntQueryParam('abc')).toBeUndefined()
    expect(parsePositiveIntQueryParam('0')).toBeUndefined()
    expect(parsePositiveIntQueryParam('-8')).toBeUndefined()
    expect(parsePositiveIntQueryParam('16.5')).toBeUndefined()
    expect(parsePositiveIntQueryParam('2147483648')).toBeUndefined()
    expect(parsePositiveIntQueryParam(null)).toBeUndefined()
  })

  it('formats weight grams for display without breaking null', () => {
    expect(formatWeightGrams(null)).toBe('—')
    expect(formatWeightGrams(1500)).toBe('1.5 kg')
    expect(formatWeightGrams(1455)).toBe('1.46 kg')
  })
})

describe('slug & URL safety helpers', () => {
  it('converts Vietnamese names including đ/Đ into valid slugs', () => {
    expect(slugifyProductName('Laptop Đồ Họa C16 Pro')).toBe('laptop-do-hoa-c16-pro')
    expect(slugifyProductName('Đỉnh cao A15 -- 2026!')).toBe('dinh-cao-a15-2026')
  })

  it('rejects backslashes, control chars, protocol-relative, javascript, and data URLs', () => {
    expect(isSafeImageUrl('https://cdn.example.com/a.png')).toBe(true)
    expect(isSafeImageUrl('/images/products/laptop-silver.svg')).toBe(true)
    expect(isSafeImageUrl('/\\evil.com/a.png')).toBe(false)
    expect(isSafeImageUrl('/\t/evil.com/a.png')).toBe(false)
    expect(isSafeImageUrl('/\n/evil.com/a.png')).toBe(false)
    expect(isSafeImageUrl('//evil.com/a.png')).toBe(false)
    expect(isSafeImageUrl('javascript:alert(1)')).toBe(false)
    expect(isSafeImageUrl('data:image/svg+xml,<svg/>')).toBe(false)
    expect(isSafeImageUrl('http://insecure.example.com/a.png')).toBe(false)
  })
})

describe('product images round-trip helpers', () => {
  const existing: ProductImageDto[] = [
    { id: 12, url: '/images/gallery-2.png', altText: 'Cạnh bên', position: 5 },
    { id: 11, url: '/images/cover-old.png', altText: 'Ảnh bìa cũ', position: 2 },
  ]

  it('identifies cover by smallest position instead of assuming 0', () => {
    expect(getCoverImage(existing)?.url).toBe('/images/cover-old.png')
    expect(getCoverImage([])).toBeNull()
  })

  it('preserves cover altText and gallery images, renumbering positions uniquely', () => {
    const next = buildProductImagesForSave(existing, '/images/cover-new.png')
    expect(next).toEqual([
      { id: 11, url: '/images/cover-new.png', altText: 'Ảnh bìa cũ', position: 0 },
      { id: 12, url: '/images/gallery-2.png', altText: 'Cạnh bên', position: 1 },
    ])
  })

  it('deduplicates gallery entry when new cover URL matches an existing gallery image', () => {
    const next = buildProductImagesForSave(existing, '/images/gallery-2.png')
    expect(next).toHaveLength(1)
    expect(next[0].url).toBe('/images/gallery-2.png')
    expect(next[0].position).toBe(0)
  })

  it('drops cover entry when cleared instead of sending empty url', () => {
    const next = buildProductImagesForSave(existing, '   ')
    expect(next).toEqual([{ id: 12, url: '/images/gallery-2.png', altText: 'Cạnh bên', position: 0 }])
  })
})

describe('SKU selection & stale request guards', () => {
  const mkVariant = (id: number, sku: string, availableQty: number, active = true): PublicVariantItem => ({
    id,
    sku,
    cpuId: 1,
    cpuBrand: 'Intel',
    cpuSeries: 'Core i5',
    cpuModel: 'i5-13420H',
    ramGb: 16,
    ssdGb: 512,
    gpuId: 1,
    gpuBrand: 'Intel',
    gpuModel: 'Iris Xe',
    gpuType: 'INTEGRATED',
    color: 'Bạc',
    listPrice: 16_000_000,
    salePrice: null,
    effectivePrice: 16_000_000,
    warrantyMonths: 12,
    availableQty,
    active,
  })

  it('handles empty variants, invalid ?sku=, late-arriving data, and all-out-of-stock fallback', () => {
    expect(resolveSelectedSku([], 'A32', 'A32', null)).toBeUndefined()

    const list = [mkVariant(1, 'A8', 0), mkVariant(2, 'A16', 2), mkVariant(3, 'A32', 1)]
    expect(resolveSelectedSku(list, null, 'UNKNOWN', null)).toBe('A16')
    expect(resolveSelectedSku(list, null, null, '3')).toBe('A32')
    expect(resolveSelectedSku(list, 'A32', 'A16', null)).toBe('A32')
    expect(resolveSelectedSku(list, 'OLD_SKU', 'A32', null)).toBe('A32')

    const allOos = [mkVariant(10, 'X1', 0), mkVariant(11, 'X2', 0)]
    expect(resolveSelectedSku(allOos, null, null, null)).toBe('X1')
  })

  it('rejects stale detail fetch responses from A -> cancel -> B race', () => {
    expect(isStaleRequest(2, 1)).toBe(true)
    expect(isStaleRequest(2, 2)).toBe(false)
  })
})

describe('misc helpers', () => {
  it('combines cpu series and model to avoid duplicate filter labels', () => {
    expect(formatCpuLabel({ id: 1, brand: 'Intel', series: 'Core i5', model: 'i5-13420H' })).toBe(
      'Core i5 i5-13420H',
    )
    expect(formatCpuLabel({ id: 2, brand: 'Intel', series: 'Core i5', model: 'Core i5' })).toBe('Core i5')
  })

  it('gates canCustomerShop across catalog, cart, auth, role, and canOpen(cart)', () => {
    vi.stubEnv('VITE_REAL_MODULES', '')
    expect(canCustomerShop(true, 'CUSTOMER')).toBe(true)
    expect(canCustomerShop(true, null)).toBe(true)
    expect(canCustomerShop(true, 'ADMIN')).toBe(false)
    expect(canCustomerShop(false, 'CUSTOMER')).toBe(false)

    vi.stubEnv('VITE_REAL_MODULES', 'auth,user,catalog,inventory')
    expect(canCustomerShop(true, 'CUSTOMER')).toBe(false)

    vi.stubEnv('VITE_REAL_MODULES', 'auth,user,catalog,cart')
    expect(canCustomerShop(true, 'CUSTOMER')).toBe(true)
    expect(canCustomerShop(true, null)).toBe(true)
    expect(canCustomerShop(true, 'ADMIN')).toBe(false)
  })

  it('formats 409 errors with fieldErrors and keeps numeric product query keys', () => {
    const err = new AppApiError({
      status: 409,
      code: 'VARIANT_SKU_EXISTS',
      message: 'Mã SKU đã tồn tại.',
      fieldErrors: { sku: 'Đã được dùng' },
    })
    expect(formatApiError(err)).toContain('Mã SKU đã tồn tại.')
    expect(formatApiError(err)).toContain('sku: Đã được dùng')
    expect(catalogQueryKeys.adminProduct(5)).toEqual(['admin', 'product', 5])
  })
})
