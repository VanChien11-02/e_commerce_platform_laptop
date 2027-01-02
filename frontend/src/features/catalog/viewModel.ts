import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { normalizeApiError } from '../../shared/api/httpClient'
import type {
  AdminVariant,
  CatalogCpu,
  CatalogFilter,
  CatalogMetadata,
  ProductImageDto,
  PublicVariantItem,
} from './types'

export const INT32_MAX = 2_147_483_647
export const PRODUCT_IMAGE_FALLBACK = '/images/products/laptop-silver.svg'
export const SKU_REGEX = /^[A-Z0-9_-]+$/
export const SLUG_REGEX = /^[a-z0-9]+(-[a-z0-9]+)*$/

export const EMPTY_CATALOG_METADATA: CatalogMetadata = {
  brands: [],
  categories: [],
  cpus: [],
  gpus: [],
}

const STRICT_INT_REGEX = /^-?\d+$/
const POSITIVE_QUERY_INT_REGEX = /^[1-9]\d*$/
const WEIGHT_KG_REGEX = /^\d+(\.\d{1,3})?$/
// eslint-disable-next-line no-control-regex
const CONTROL_CHAR_REGEX = /[\u0000-\u001F\u007F]/

export type ParseResult<T> = { ok: true; value: T } | { ok: false; error: string }

export function parseRequiredInt(
  raw: string,
  label: string,
  opts: { min?: number; max?: number; digitsHint?: boolean } = {},
): ParseResult<number> {
  const trimmed = raw.trim()
  if (!trimmed) {
    return { ok: false, error: `${label} không được để trống.` }
  }
  if (!STRICT_INT_REGEX.test(trimmed)) {
    const suffix = opts.digitsHint ? ' (chỉ nhập chữ số, không dùng dấu chấm hay phẩy).' : '.'
    return { ok: false, error: `${label} phải là số nguyên hợp lệ${suffix}` }
  }
  const value = Number(trimmed)
  const min = opts.min ?? 1
  const max = opts.max ?? INT32_MAX
  if (!Number.isSafeInteger(value)) {
    return { ok: false, error: `${label} vượt giới hạn số nguyên an toàn.` }
  }
  if (value < min) {
    const suffix = opts.digitsHint ? ' (chỉ nhập chữ số).' : '.'
    return { ok: false, error: `${label} phải lớn hơn hoặc bằng ${min}${suffix}` }
  }
  if (value > max) {
    return { ok: false, error: `${label} vượt giới hạn cho phép (${max}).` }
  }
  return { ok: true, value }
}

export function parseOptionalPositiveInt(
  raw: string,
  label: string,
  opts: { max?: number; digitsHint?: boolean } = {},
): ParseResult<number | null> {
  const trimmed = raw.trim()
  if (!trimmed) {
    return { ok: true, value: null }
  }
  return parseRequiredInt(trimmed, label, {
    min: 1,
    max: opts.max ?? INT32_MAX,
    digitsHint: opts.digitsHint ?? true,
  })
}

export function parseOptionalWeightKgToGrams(raw: string): ParseResult<number | null> {
  const trimmed = raw.trim()
  if (!trimmed) {
    return { ok: true, value: null }
  }
  const commaCount = (trimmed.match(/,/g) ?? []).length
  if (commaCount > 1) {
    return { ok: false, error: 'Khối lượng (kg) không hợp lệ (ví dụ: 1.5 hoặc 1,455).' }
  }
  const normalized = commaCount === 1 ? trimmed.replace(',', '.') : trimmed
  if (!WEIGHT_KG_REGEX.test(normalized)) {
    return {
      ok: false,
      error: 'Khối lượng (kg) phải là số dương tối đa 3 chữ số thập phân (ví dụ: 1.5 hoặc 1.455).',
    }
  }
  const kg = Number(normalized)
  if (!Number.isFinite(kg) || kg <= 0) {
    return { ok: false, error: 'Khối lượng (kg) phải lớn hơn 0.' }
  }
  const grams = Math.round(kg * 1000)
  if (!Number.isSafeInteger(grams) || grams <= 0 || grams > INT32_MAX) {
    return { ok: false, error: 'Khối lượng quy đổi ra gram vượt giới hạn cho phép.' }
  }
  return { ok: true, value: grams }
}

export function parsePositiveIntQueryParam(raw: string | null): number | undefined {
  if (!raw) return undefined
  const trimmed = raw.trim()
  if (!POSITIVE_QUERY_INT_REGEX.test(trimmed)) return undefined
  const value = Number(trimmed)
  if (!Number.isSafeInteger(value) || value <= 0 || value > INT32_MAX) return undefined
  return value
}

export function slugifyProductName(raw: string): string {
  return raw
    .trim()
    .replace(/[đĐ]/g, 'd')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
}

export function isSafeImageUrl(url: string): boolean {
  const trimmed = url.trim()
  if (!trimmed) return false
  if (CONTROL_CHAR_REGEX.test(trimmed)) return false
  if (trimmed.includes('\\')) return false
  if (trimmed.startsWith('https://')) return trimmed.length > 'https://'.length
  if (trimmed.startsWith('/') && !trimmed.startsWith('//')) return true
  return false
}

export function getCoverImage(images: ProductImageDto[]): ProductImageDto | null {
  if (!images || images.length === 0) return null
  return [...images].sort((a, b) => a.position - b.position)[0] ?? null
}

export function buildProductImagesForSave(
  existingImages: ProductImageDto[],
  coverUrl: string,
  altText?: string | null,
): ProductImageDto[] {
  const sorted = [...existingImages].sort((a, b) => a.position - b.position)
  const trimmedCover = coverUrl.trim()

  if (!trimmedCover) {
    // Bỏ phần tử bìa hiện tại (position nhỏ nhất), đánh lại position liên tục từ 0.
    return sorted.slice(1).map((img, idx) => ({
      id: img.id,
      url: img.url.trim(),
      altText: img.altText ?? null,
      position: idx,
    }))
  }

  const currentCover = sorted[0] ?? null
  const nextCoverAlt = altText !== undefined ? altText : (currentCover?.altText ?? null)
  const remaining = sorted.slice(1).filter(img => img.url.trim() !== trimmedCover)

  return [
    {
      id: currentCover?.id ?? null,
      url: trimmedCover,
      altText: nextCoverAlt,
      position: 0,
    },
    ...remaining.map((img, idx) => ({
      id: img.id,
      url: img.url.trim(),
      altText: img.altText ?? null,
      position: idx + 1,
    })),
  ]
}

export function formatCpuLabel(cpu: CatalogCpu): string {
  const series = cpu.series?.trim() ?? ''
  const model = cpu.model?.trim() ?? ''
  if (!series) return model
  if (!model || model.toLowerCase().includes(series.toLowerCase())) return model || series
  return `${series} ${model}`
}

export function formatWeightGrams(weightGrams: number | null): string {
  if (weightGrams === null || weightGrams <= 0) return '—'
  const formatted = (weightGrams / 1000).toFixed(2).replace(/\.?0+$/, '')
  return `${formatted} kg`
}

export function formatAdminVariantConfig(v: AdminVariant): string {
  const ssd = v.ssdGb >= 1024 && v.ssdGb % 1024 === 0 ? `${v.ssdGb / 1024} TB` : `${v.ssdGb} GB`
  return `${v.cpuModel} · ${v.ramGb} GB RAM · ${ssd} SSD · ${v.gpuModel} · ${v.color}`
}

export function resolveSelectedSku(
  variants: PublicVariantItem[],
  pickedSku: string | null,
  requestedSku: string | null,
  requestedVariantId: string | null,
): string | undefined {
  if (variants.length === 0) return undefined

  if (pickedSku) {
    const matchPicked = variants.find(v => v.sku.toUpperCase() === pickedSku.trim().toUpperCase())
    if (matchPicked) return matchPicked.sku
  }

  if (requestedSku) {
    const matchReq = variants.find(v => v.sku.toUpperCase() === requestedSku.trim().toUpperCase())
    if (matchReq) return matchReq.sku
  }

  const parsedId = parsePositiveIntQueryParam(requestedVariantId)
  if (parsedId !== undefined) {
    const matchById = variants.find(v => v.id === parsedId)
    if (matchById) return matchById.sku
  }

  const firstAvailable = variants.find(v => (v.active ?? true) && v.availableQty > 0)
  return firstAvailable?.sku ?? variants[0]?.sku
}

export function isStaleRequest(latestRequestId: number, currentRequestId: number): boolean {
  return latestRequestId !== currentRequestId
}

export function canCustomerShop(canOpenCart: boolean, userRole?: string | null): boolean {
  const catalogMock = isModuleMockEnabled('catalog')
  const cartMock = isModuleMockEnabled('cart')
  const authMock = isModuleMockEnabled('auth')
  const sameSource = catalogMock === cartMock && cartMock === authMock
  return canOpenCart && sameSource && userRole !== 'ADMIN'
}

export function formatApiError(err: unknown): string {
  const apiErr = normalizeApiError(err)
  const entries = apiErr.fieldErrors ? Object.entries(apiErr.fieldErrors) : []
  if (entries.length === 0) return apiErr.message
  const details = entries.map(([field, msg]) => `${field}: ${msg}`).join(' · ')
  return `${apiErr.message} (${details})`
}

export function handleImageError(event: { currentTarget: HTMLImageElement }) {
  const img = event.currentTarget
  if (img.dataset.fallbackApplied === '1') return
  img.dataset.fallbackApplied = '1'
  img.src = PRODUCT_IMAGE_FALLBACK
}

export const catalogQueryKeys = {
  metadata: ['catalog', 'metadata'] as const,
  products: (filter: CatalogFilter) => ['catalog', 'products', filter] as const,
  detail: (slug: string) => ['catalog', 'product', slug] as const,
  adminProducts: ['admin', 'products'] as const,
  adminProduct: (id: number) => ['admin', 'product', id] as const,
  // Khớp chính xác prefix với inventoryQueryKeys của PR #15.
  catalogRoot: ['catalog'] as const,
  adminProductsRoot: ['admin', 'products'] as const,
  adminProductRoot: ['admin', 'product'] as const,
  adminInventoryRoot: ['admin', 'inventory'] as const,
  adminMovementsRoot: ['admin', 'movements'] as const,
}
