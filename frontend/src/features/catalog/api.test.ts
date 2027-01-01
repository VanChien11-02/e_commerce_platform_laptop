import { afterEach, describe, expect, it, vi } from 'vitest'
import { AppApiError, httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import {
  fetchAdminProductDetail,
  fetchAdminProducts,
  fetchCatalogMetadata,
  fetchCatalogProducts,
  fetchProductDetail,
  readMockAdminProductDetailSync,
  readMockProductDetailSync,
  saveAdminProduct,
  saveAdminVariant,
  toSaveProductPayload,
  toSaveVariantPayload,
  toggleAdminVariantActive,
} from './api'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
  mockStore.reset()
})

describe('catalog HTTP payload whitelists', () => {
  it('strips extra fields, keeps description as empty string, and preserves active: false', () => {
    const dirty = {
      id: 99,
      coverImageUrl: '/images/bad-extra.png',
      weightKg: 1.5,
      generation: 'Gen 13',
      highlights: 'Pin khỏe',
      limitations: 'Nặng',
      brandId: 1,
      name: '  Laptop Test  ',
      slug: '  laptop-test  ',
      description: '   ',
      screen: '   ',
      weightGrams: null,
      active: false,
      categoryIds: [1, 2],
      images: [{ id: 10, url: ' /images/a.png ', altText: '   ', position: 0 }],
    }
    const payload = toSaveProductPayload(dirty)
    expect(payload).toEqual({
      brandId: 1,
      name: 'Laptop Test',
      slug: 'laptop-test',
      description: '',
      screen: null,
      weightGrams: null,
      active: false,
      categoryIds: [1, 2],
      images: [{ id: 10, url: '/images/a.png', altText: null, position: 0 }],
    })
    expect('id' in payload).toBe(false)
    expect('coverImageUrl' in payload).toBe(false)
    expect('weightKg' in payload).toBe(false)
    expect('generation' in payload).toBe(false)
    expect('highlights' in payload).toBe(false)
    expect('limitations' in payload).toBe(false)
  })

  it('strips id/productId from variant payload and preserves active: false', () => {
    const dirty = {
      id: 50,
      productId: 1,
      sku: '  a32-pro  ',
      cpuId: 2,
      ramGb: 32,
      ssdGb: 1024,
      gpuId: 1,
      color: '  Bạc  ',
      listPrice: 20_000_000,
      salePrice: null,
      warrantyMonths: 12,
      active: false,
    }
    const payload = toSaveVariantPayload(dirty)
    expect(payload).toEqual({
      sku: 'A32-PRO',
      cpuId: 2,
      ramGb: 32,
      ssdGb: 1024,
      gpuId: 1,
      color: 'Bạc',
      listPrice: 20_000_000,
      salePrice: null,
      warrantyMonths: 12,
      active: false,
    })
    expect('id' in payload).toBe(false)
    expect('productId' in payload).toBe(false)
  })
})

describe('catalog real API mode', () => {
  it('calls public and admin read endpoints cleanly and strips undefined params', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'auth,user,catalog,inventory')
    const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)

    await fetchCatalogMetadata()
    await fetchCatalogProducts({ ramGb: 32, q: '   ', brandId: undefined, sort: 'price_asc' })
    await fetchAdminProducts()
    await fetchAdminProductDetail(5)

    expect(get).toHaveBeenNthCalledWith(1, '/catalog/metadata')
    expect(get).toHaveBeenNthCalledWith(2, '/products', { params: { ramGb: 32, sort: 'price_asc' } })
    expect(get).toHaveBeenNthCalledWith(3, '/admin/products')
    expect(get).toHaveBeenNthCalledWith(4, '/admin/products/5')
  })

  it('returns null on 404 from fetchProductDetail and throws on 500', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'auth,user,catalog,inventory')
    vi.spyOn(httpClient, 'get').mockRejectedValueOnce({ isAxiosError: true, response: { status: 404 } })
    expect(await fetchProductDetail('khong-ton-tai')).toBeNull()

    vi.spyOn(httpClient, 'get').mockRejectedValueOnce(
      new AppApiError({ status: 500, code: 'INTERNAL_ERROR', message: 'Boom' }),
    )
    await expect(fetchProductDetail('loi-server')).rejects.toMatchObject({ status: 500 })
  })

  it('sends { active } body on PATCH /admin/variants/{id}/active', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'auth,user,catalog,inventory')
    const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: { id: 7, active: false } } as never)

    await toggleAdminVariantActive(7, false)

    expect(patch).toHaveBeenCalledWith('/admin/variants/7/active', { active: false })
  })

  it('sends whitelisted POST/PUT payloads for products and variants', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'auth,user,catalog,inventory')
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: { id: 5 } } as never)

    await saveAdminProduct({
      id: 5,
      brandId: 1,
      name: 'Laptop A15',
      slug: 'laptop-a15',
      description: '',
      screen: '15.6" FHD',
      weightGrams: 1500,
      active: true,
      categoryIds: [1],
      images: [],
      generation: 'Gen 13',
      coverImageUrl: '/images/a.png',
    })
    expect(put).toHaveBeenNthCalledWith(1, '/admin/products/5', {
      brandId: 1,
      name: 'Laptop A15',
      slug: 'laptop-a15',
      description: '',
      screen: '15.6" FHD',
      weightGrams: 1500,
      active: true,
      categoryIds: [1],
      images: [],
    })

    await saveAdminVariant(5, {
      id: 101,
      sku: 'a15-16',
      cpuId: 1,
      ramGb: 16,
      ssdGb: 512,
      gpuId: 1,
      color: 'Bạc',
      listPrice: 17_000_000,
      salePrice: null,
      warrantyMonths: 12,
      active: false,
    })
    expect(put).toHaveBeenNthCalledWith(2, '/admin/variants/101', {
      sku: 'A15-16',
      cpuId: 1,
      ramGb: 16,
      ssdGb: 512,
      gpuId: 1,
      color: 'Bạc',
      listPrice: 17_000_000,
      salePrice: null,
      warrantyMonths: 12,
      active: false,
    })
  })
})

describe('catalog mock mode edge cases', () => {
  it('keeps existing cover image untouched without duplicating when cover input is cleared in demo', async () => {
    vi.stubEnv('VITE_REAL_MODULES', '')
    const detail = readMockAdminProductDetailSync(1)!
    const beforeImages = detail.images.map(i => ({ ...i }))
    expect(beforeImages.length).toBeGreaterThan(0)

    await saveAdminProduct({
      id: detail.id,
      brandId: detail.brandId,
      name: detail.name,
      slug: detail.slug,
      description: detail.description,
      screen: detail.screen,
      weightGrams: null,
      active: detail.active,
      categoryIds: detail.categoryIds,
      images: [],
      coverImageUrl: '   ',
      generation: detail.generation,
      highlights: detail.highlights,
      limitations: detail.limitations,
    })

    const after = readMockAdminProductDetailSync(1)!
    expect(after.images).toEqual(beforeImages)
    expect(after.weightGrams).toBeNull()
    expect(after.highlights).toBe(detail.highlights)
    expect(after.limitations).toBe(detail.limitations)
    expect(readMockProductDetailSync(detail.slug)?.weightGrams).toBeNull()
  })
})
