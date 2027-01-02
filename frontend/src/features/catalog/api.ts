import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient, normalizeApiError } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { Product as MockProduct, ProductVariant as MockVariant } from '../../shared/mock/types'
import { effectiveVariantPrice } from '../../shared/utils/format'
import type {
  AdminProductDetail,
  AdminProductSummary,
  AdminVariant,
  CatalogFilter,
  CatalogMetadata,
  CatalogProductMatch,
  MockProductExtras,
  ProductImageDto,
  PublicProductDetail,
  PublicVariantItem,
  SaveProductInput,
  SaveVariantInput,
} from './types'

function blankToNull(value: string | null | undefined): string | null {
  if (value === null || value === undefined) return null
  const trimmed = value.trim()
  return trimmed ? trimmed : null
}

function weightKgToGrams(weightKg: number): number | null {
  return Number.isFinite(weightKg) && weightKg > 0 ? Math.round(weightKg * 1000) : null
}

export function toSaveProductPayload(input: SaveProductInput): SaveProductInput {
  return {
    brandId: input.brandId,
    name: input.name.trim(),
    slug: input.slug.trim().toLowerCase(),
    // products.description là NOT NULL DEFAULT '' ở DB và backend không gọi blankToNull.
    description: input.description?.trim() ?? '',
    screen: blankToNull(input.screen),
    weightGrams: input.weightGrams,
    active: input.active,
    categoryIds: [...input.categoryIds],
    images: input.images.map(img => ({
      id: img.id ?? null,
      url: img.url.trim(),
      altText: blankToNull(img.altText),
      position: img.position,
    })),
  }
}

export function toSaveVariantPayload(input: SaveVariantInput): SaveVariantInput {
  return {
    sku: input.sku.trim().toUpperCase(),
    cpuId: input.cpuId,
    ramGb: input.ramGb,
    ssdGb: input.ssdGb,
    gpuId: input.gpuId,
    color: input.color.trim(),
    listPrice: input.listPrice,
    salePrice: input.salePrice,
    warrantyMonths: input.warrantyMonths,
    active: input.active,
  }
}

function buildFilterParams(filter: CatalogFilter): Record<string, string | number | boolean> {
  const params: Record<string, string | number | boolean> = {}
  const q = blankToNull(filter.q)
  if (q) params.q = q
  if (filter.brandId !== undefined) params.brandId = filter.brandId
  if (filter.categoryId !== undefined) params.categoryId = filter.categoryId
  if (filter.cpuId !== undefined) params.cpuId = filter.cpuId
  if (filter.gpuId !== undefined) params.gpuId = filter.gpuId
  if (filter.gpuType) params.gpuType = filter.gpuType
  if (filter.ramGb !== undefined) params.ramGb = filter.ramGb
  if (filter.ssdGb !== undefined) params.ssdGb = filter.ssdGb
  if (filter.minPrice !== undefined) params.minPrice = filter.minPrice
  if (filter.maxPrice !== undefined) params.maxPrice = filter.maxPrice
  if (filter.sort) params.sort = filter.sort
  if (filter.includeOutOfStock !== undefined) params.includeOutOfStock = filter.includeOutOfStock
  return params
}

function mapMockImages(productId: number): ProductImageDto[] {
  return mockStore
    .getState()
    .productImages.filter(img => img.productId === productId)
    .sort((a, b) => a.position - b.position)
    .map(img => ({
      id: img.id,
      url: img.url,
      altText: null,
      position: img.position,
    }))
}

function mapMockAdminVariant(v: MockVariant): AdminVariant {
  const state = mockStore.getState()
  const cpu = state.cpus.find(c => c.id === v.cpuId)
  const gpu = state.gpus.find(g => g.id === v.gpuId)
  const inv = mockStore.getSkuInventory(v.id)
  return {
    id: v.id,
    productId: v.productId,
    sku: v.sku,
    cpuId: v.cpuId,
    cpuBrand: cpu?.brand ?? '',
    cpuSeries: cpu?.series ?? '',
    cpuModel: cpu?.model ?? '',
    ramGb: v.ramGb,
    ssdGb: v.ssdGb,
    gpuId: v.gpuId,
    gpuBrand: gpu?.brand ?? '',
    gpuModel: gpu?.model ?? '',
    gpuType: gpu?.type ?? 'INTEGRATED',
    color: v.color,
    listPrice: v.listPrice,
    salePrice: v.salePrice,
    effectivePrice: effectiveVariantPrice(v.listPrice, v.salePrice),
    warrantyMonths: v.warrantyMonths,
    active: v.active,
    onHand: inv.onHand,
    temporaryQty: inv.temporaryQty,
    confirmedQty: inv.confirmedQty,
    availableQty: inv.availableQty,
  }
}

function mapMockProductDetailAdmin(p: MockProduct): AdminProductDetail {
  const state = mockStore.getState()
  const brand = state.brands.find(b => b.id === p.brandId)
  const variants = state.variants.filter(v => v.productId === p.id).map(mapMockAdminVariant)
  return {
    id: p.id,
    brandId: p.brandId,
    brandName: brand?.name ?? '',
    name: p.name,
    slug: p.slug,
    description: p.description,
    screen: blankToNull(p.screen),
    weightGrams: weightKgToGrams(p.weightKg),
    active: p.active,
    createdAt: '',
    categoryIds: [...p.categoryIds].sort((a, b) => a - b),
    images: mapMockImages(p.id),
    variants,
    generation: p.generation,
    highlights: p.highlights,
    limitations: p.limitations,
  }
}

export function readMockCatalogMetadataSync(): CatalogMetadata {
  const state = mockStore.getState()
  return {
    brands: state.brands.map(b => ({ id: b.id, name: b.name })),
    categories: state.categories.map(c => ({ id: c.id, name: c.name })),
    cpus: state.cpus.map(c => ({ id: c.id, brand: c.brand, series: c.series, model: c.model })),
    gpus: state.gpus.map(g => ({ id: g.id, brand: g.brand, model: g.model, type: g.type })),
  }
}

export function readMockCatalogProductsSync(filter: CatalogFilter): CatalogProductMatch[] {
  const state = mockStore.getState()
  return mockStore.filterCatalogProducts(filter).map(m => {
    const v = m.selectedVariant
    const cpu = state.cpus.find(c => c.id === v.cpuId)
    const gpu = state.gpus.find(g => g.id === v.gpuId)
    return {
      productId: m.product.id,
      slug: m.product.slug,
      name: m.product.name,
      brandId: m.product.brandId,
      brandName: m.brandName,
      screen: blankToNull(m.product.screen),
      weightGrams: weightKgToGrams(m.product.weightKg),
      coverImageUrl: m.coverImage || null,
      categoryIds: [...m.product.categoryIds].sort((a, b) => a - b),
      selectedVariantId: v.id,
      selectedSku: v.sku,
      cpuModel: cpu?.model ?? v.cpuModel,
      ramGb: v.ramGb,
      ssdGb: v.ssdGb,
      gpuModel: gpu?.model ?? v.gpuModel,
      gpuType: v.gpuType,
      color: v.color,
      listPrice: v.listPrice,
      salePrice: v.salePrice,
      displayPrice: v.price,
      warrantyMonths: v.warrantyMonths,
      availableQty: v.availableQty,
      matchingVariantCount: m.matchedVariantCount,
    }
  })
}

export function readMockProductDetailSync(slug: string): PublicProductDetail | null {
  const detail = mockStore.getProductBySlug(slug)
  if (!detail) return null
  const state = mockStore.getState()
  const { product, brand, images, variants } = detail
  const publicVariants: PublicVariantItem[] = variants.map(v => {
    const cpu = state.cpus.find(c => c.id === v.cpuId)
    const gpu = state.gpus.find(g => g.id === v.gpuId)
    return {
      id: v.id,
      sku: v.sku,
      cpuId: v.cpuId,
      cpuBrand: cpu?.brand ?? '',
      cpuSeries: cpu?.series ?? '',
      cpuModel: cpu?.model ?? v.cpuModel,
      ramGb: v.ramGb,
      ssdGb: v.ssdGb,
      gpuId: v.gpuId,
      gpuBrand: gpu?.brand ?? '',
      gpuModel: gpu?.model ?? v.gpuModel,
      gpuType: v.gpuType,
      color: v.color,
      listPrice: v.listPrice,
      salePrice: v.salePrice,
      effectivePrice: v.price,
      warrantyMonths: v.warrantyMonths,
      availableQty: v.inventory.availableQty,
      active: v.active,
    }
  })
  return {
    id: product.id,
    slug: product.slug,
    name: product.name,
    brandId: product.brandId,
    brandName: brand.name,
    description: product.description,
    screen: blankToNull(product.screen),
    weightGrams: weightKgToGrams(product.weightKg),
    categoryIds: [...product.categoryIds].sort((a, b) => a - b),
    images: images.map(img => ({
      id: img.id,
      url: img.url,
      altText: null,
      position: img.position,
    })),
    variants: publicVariants,
    generation: product.generation,
    highlights: product.highlights,
    limitations: product.limitations,
  }
}

export function readMockAdminProductsSync(): AdminProductSummary[] {
  const state = mockStore.getState()
  return state.products.map(p => {
    const brand = state.brands.find(b => b.id === p.brandId)
    const variants = state.variants.filter(v => v.productId === p.id)
    const activeCount = variants.filter(v => v.active).length
    const totalAvailableQty = variants.reduce((sum, v) => sum + mockStore.getSkuInventory(v.id).availableQty, 0)
    return {
      id: p.id,
      brandId: p.brandId,
      brandName: brand?.name ?? '',
      name: p.name,
      slug: p.slug,
      screen: blankToNull(p.screen),
      weightGrams: weightKgToGrams(p.weightKg),
      active: p.active,
      createdAt: '',
      categoryIds: [...p.categoryIds].sort((a, b) => a - b),
      coverImageUrl: mockStore.getProductCoverImage(p.id) || null,
      variantCount: variants.length,
      activeVariantCount: activeCount,
      totalAvailableQty,
      generation: p.generation,
    }
  })
}

export function readMockAdminProductDetailSync(id: number): AdminProductDetail | null {
  const product = mockStore.getState().products.find(p => p.id === id)
  return product ? mapMockProductDetailAdmin(product) : null
}

export async function fetchCatalogMetadata(): Promise<CatalogMetadata> {
  if (isModuleMockEnabled('catalog')) {
    return readMockCatalogMetadataSync()
  }
  const res = await httpClient.get<CatalogMetadata>('/catalog/metadata')
  return res.data
}

export async function fetchCatalogProducts(filter: CatalogFilter): Promise<CatalogProductMatch[]> {
  if (isModuleMockEnabled('catalog')) {
    return readMockCatalogProductsSync(filter)
  }
  const res = await httpClient.get<CatalogProductMatch[]>('/products', { params: buildFilterParams(filter) })
  return res.data
}

export async function fetchProductDetail(slug: string): Promise<PublicProductDetail | null> {
  if (isModuleMockEnabled('catalog')) {
    return readMockProductDetailSync(slug)
  }
  try {
    const res = await httpClient.get<PublicProductDetail>(`/products/${encodeURIComponent(slug)}`)
    return res.data
  } catch (err) {
    const axiosStatus = (err as { response?: { status?: number } } | null)?.response?.status
    if (axiosStatus === 404 || normalizeApiError(err).status === 404) {
      return null
    }
    throw err
  }
}

export async function fetchAdminProducts(): Promise<AdminProductSummary[]> {
  if (isModuleMockEnabled('catalog')) {
    return readMockAdminProductsSync()
  }
  const res = await httpClient.get<AdminProductSummary[]>('/admin/products')
  return res.data
}

export async function fetchAdminProductDetail(id: number): Promise<AdminProductDetail> {
  if (isModuleMockEnabled('catalog')) {
    const detail = readMockAdminProductDetailSync(id)
    if (!detail) {
      throw new Error('Không tìm thấy mẫu laptop.')
    }
    return detail
  }
  const res = await httpClient.get<AdminProductDetail>(`/admin/products/${id}`)
  return res.data
}

export async function saveAdminProduct(
  input: SaveProductInput & { id?: number } & MockProductExtras,
): Promise<AdminProductDetail> {
  const payload = toSaveProductPayload(input)
  if (isModuleMockEnabled('catalog')) {
    const existing = input.id ? mockStore.getState().products.find(p => p.id === input.id) : undefined
    // Truyền nguyên giá trị ô nhập coverImageUrl (không suy ra từ payload.images[0])
    // để tránh đè nhầm ảnh gallery lên position 0 khi người dùng xóa trống ô bìa.
    const saved = mockStore.upsertProduct({
      id: input.id,
      brandId: payload.brandId,
      categoryIds: payload.categoryIds,
      slug: payload.slug,
      name: payload.name,
      generation: input.generation ?? existing?.generation ?? '',
      screen: payload.screen ?? '',
      weightKg: payload.weightGrams !== null ? payload.weightGrams / 1000 : 0,
      description: payload.description,
      highlights: input.highlights ?? existing?.highlights ?? '',
      limitations: input.limitations ?? existing?.limitations ?? '',
      active: payload.active,
      coverImageUrl: input.coverImageUrl?.trim() || undefined,
    })
    return mapMockProductDetailAdmin(saved)
  }
  if (input.id !== undefined) {
    const res = await httpClient.put<AdminProductDetail>(`/admin/products/${input.id}`, payload)
    return res.data
  }
  const res = await httpClient.post<AdminProductDetail>('/admin/products', payload)
  return res.data
}

export async function saveAdminVariant(
  productId: number,
  input: SaveVariantInput & { id?: number },
): Promise<AdminVariant> {
  const payload = toSaveVariantPayload(input)
  if (isModuleMockEnabled('catalog')) {
    const saved = mockStore.upsertVariant({
      id: input.id,
      productId,
      ...payload,
    })
    return mapMockAdminVariant(saved)
  }
  if (input.id !== undefined) {
    const res = await httpClient.put<AdminVariant>(`/admin/variants/${input.id}`, payload)
    return res.data
  }
  const res = await httpClient.post<AdminVariant>(`/admin/products/${productId}/variants`, payload)
  return res.data
}

export async function toggleAdminVariantActive(variantId: number, active: boolean): Promise<AdminVariant> {
  if (isModuleMockEnabled('catalog')) {
    const existing = mockStore.getState().variants.find(v => v.id === variantId)
    if (existing && existing.active === active) {
      return mapMockAdminVariant(existing)
    }
    return mapMockAdminVariant(mockStore.toggleVariantActive(variantId))
  }
  const res = await httpClient.patch<AdminVariant>(`/admin/variants/${variantId}/active`, { active })
  return res.data
}
