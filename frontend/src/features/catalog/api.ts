import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore, type CatalogFilter, type CatalogProductMatch } from '../../shared/mock/mockStore'
import type { Product, ProductVariant } from '../../shared/mock/types'

export async function fetchCatalogProducts(filter: CatalogFilter): Promise<CatalogProductMatch[]> {
  if (isModuleMockEnabled('catalog')) {
    return mockStore.filterCatalogProducts(filter)
  }
  // TV5 cập nhật đường dẫn/DTO khi backend /api/v1/products sẵn sàng
  const res = await httpClient.get<CatalogProductMatch[]>('/products', { params: filter })
  return res.data
}

export async function fetchProductDetail(slug: string) {
  if (isModuleMockEnabled('catalog')) {
    return mockStore.getProductBySlug(slug)
  }
  const res = await httpClient.get<ReturnType<typeof mockStore.getProductBySlug>>(`/products/${slug}`)
  return res.data
}

export async function saveAdminProduct(input: Omit<Product, 'id'> & { id?: number; coverImageUrl?: string }) {
  if (isModuleMockEnabled('catalog')) {
    return mockStore.upsertProduct(input)
  }
  if (input.id) {
    const res = await httpClient.put<Product>(`/admin/products/${input.id}`, input)
    return res.data
  }
  const res = await httpClient.post<Product>('/admin/products', input)
  return res.data
}

export async function saveAdminVariant(input: Omit<ProductVariant, 'id'> & { id?: number }) {
  if (isModuleMockEnabled('catalog')) {
    return mockStore.upsertVariant(input)
  }
  if (input.id) {
    const res = await httpClient.put<ProductVariant>(`/admin/variants/${input.id}`, input)
    return res.data
  }
  const res = await httpClient.post<ProductVariant>(`/admin/products/${input.productId}/variants`, input)
  return res.data
}

export async function toggleAdminVariantActive(variantId: number) {
  if (isModuleMockEnabled('catalog')) {
    return mockStore.toggleVariantActive(variantId)
  }
  const res = await httpClient.patch<ProductVariant>(`/admin/variants/${variantId}/active`)
  return res.data
}
