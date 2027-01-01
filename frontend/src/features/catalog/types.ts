export type GpuType = 'INTEGRATED' | 'DEDICATED'

export interface CatalogBrand {
  id: number
  name: string
}

export interface CatalogCategory {
  id: number
  name: string
}

export interface CatalogCpu {
  id: number
  brand: string
  series: string
  model: string
}

export interface CatalogGpu {
  id: number
  brand: string
  model: string
  type: GpuType
}

export interface CatalogMetadata {
  brands: CatalogBrand[]
  categories: CatalogCategory[]
  cpus: CatalogCpu[]
  gpus: CatalogGpu[]
}

export interface CatalogFilter {
  q?: string
  brandId?: number
  categoryId?: number
  cpuId?: number
  gpuId?: number
  gpuType?: GpuType
  ramGb?: number
  ssdGb?: number
  minPrice?: number
  maxPrice?: number
  sort?: 'price_asc' | 'price_desc'
  includeOutOfStock?: boolean
}

export interface CatalogProductMatch {
  productId: number
  slug: string
  name: string
  brandId: number
  brandName: string
  screen: string | null
  weightGrams: number | null
  coverImageUrl: string | null
  categoryIds: number[]
  selectedVariantId: number
  selectedSku: string
  cpuModel: string
  ramGb: number
  ssdGb: number
  gpuModel: string
  gpuType: GpuType
  color: string
  listPrice: number
  salePrice: number | null
  displayPrice: number
  warrantyMonths: number
  availableQty: number
  matchingVariantCount: number
}

export interface ProductImageDto {
  id: number | null
  url: string
  altText: string | null
  position: number
}

export interface PublicVariantItem {
  id: number
  sku: string
  cpuId: number
  cpuBrand: string
  cpuSeries: string
  cpuModel: string
  ramGb: number
  ssdGb: number
  gpuId: number
  gpuBrand: string
  gpuModel: string
  gpuType: GpuType
  color: string
  listPrice: number
  salePrice: number | null
  effectivePrice: number
  warrantyMonths: number
  availableQty: number
  /** Backend public API chỉ trả SKU active; trường này giữ lại cho mock mode. */
  active?: boolean
}

export interface PublicProductDetail {
  id: number
  slug: string
  name: string
  brandId: number
  brandName: string
  description: string
  screen: string | null
  weightGrams: number | null
  categoryIds: number[]
  images: ProductImageDto[]
  variants: PublicVariantItem[]
  /** Các trường bổ sung chỉ tồn tại ở mockStore. */
  generation?: string
  highlights?: string
  limitations?: string
}

export interface AdminProductSummary {
  id: number
  brandId: number
  brandName: string
  name: string
  slug: string
  screen: string | null
  weightGrams: number | null
  active: boolean
  createdAt: string
  categoryIds: number[]
  coverImageUrl: string | null
  variantCount: number
  activeVariantCount: number
  totalAvailableQty: number
  generation?: string
}

export interface AdminVariant {
  id: number
  productId: number
  sku: string
  cpuId: number
  cpuBrand: string
  cpuSeries: string
  cpuModel: string
  ramGb: number
  ssdGb: number
  gpuId: number
  gpuBrand: string
  gpuModel: string
  gpuType: GpuType
  color: string
  listPrice: number
  salePrice: number | null
  effectivePrice: number
  warrantyMonths: number
  active: boolean
  onHand: number
  temporaryQty: number
  confirmedQty: number
  availableQty: number
}

export interface AdminProductDetail {
  id: number
  brandId: number
  brandName: string
  name: string
  slug: string
  description: string
  screen: string | null
  weightGrams: number | null
  active: boolean
  createdAt: string
  categoryIds: number[]
  images: ProductImageDto[]
  variants: AdminVariant[]
  generation?: string
  highlights?: string
  limitations?: string
}

export interface SaveProductInput {
  brandId: number
  name: string
  slug: string
  description: string
  screen: string | null
  weightGrams: number | null
  active: boolean
  categoryIds: number[]
  images: ProductImageDto[]
}

/** Chỉ sử dụng khi lưu vào mockStore để không mất metadata demo & tránh đè nhầm ảnh bìa. */
export interface MockProductExtras {
  generation?: string
  highlights?: string
  limitations?: string
  coverImageUrl?: string
}

export interface SaveVariantInput {
  sku: string
  cpuId: number
  ramGb: number
  ssdGb: number
  gpuId: number
  color: string
  listPrice: number
  salePrice: number | null
  warrantyMonths: number
  active: boolean
}
