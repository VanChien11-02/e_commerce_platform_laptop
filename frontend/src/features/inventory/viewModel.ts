import { normalizeApiError } from '../../shared/api/httpClient'
import type { InventorySku, MovementFilter, Supplier } from './types'

export const INT32_MIN = -2_147_483_648
export const INT32_MAX = 2_147_483_647

const STRICT_INT_REGEX = /^-?\d+$/

export interface ImportDraftLine {
  variantId: string
  quantity: string
  unitCost: string
}

export type ParseIntResult = { ok: true; value: number } | { ok: false; error: string }

export interface ParseIntOptions {
  min?: number
  max?: number
  nonZero?: boolean
}

export function parseRequiredInt(raw: string, label: string, opts: ParseIntOptions = {}): ParseIntResult {
  const trimmed = raw.trim()
  if (!trimmed) {
    return { ok: false, error: `${label} không được để trống.` }
  }
  if (!STRICT_INT_REGEX.test(trimmed)) {
    return { ok: false, error: `${label} phải là số nguyên hợp lệ.` }
  }
  const value = Number(trimmed)
  const min = opts.min ?? INT32_MIN
  const max = opts.max ?? INT32_MAX
  if (!Number.isSafeInteger(value)) {
    return { ok: false, error: `${label} vượt giới hạn số nguyên an toàn.` }
  }
  if (opts.nonZero && value === 0) {
    return { ok: false, error: `${label} phải khác 0.` }
  }
  if (value < min) {
    return { ok: false, error: `${label} phải lớn hơn hoặc bằng ${min}.` }
  }
  if (value > max) {
    return { ok: false, error: `${label} vượt giới hạn cho phép (${max}).` }
  }
  return { ok: true, value }
}

export function formatApiError(err: unknown): string {
  const apiErr = normalizeApiError(err)
  const entries = apiErr.fieldErrors ? Object.entries(apiErr.fieldErrors) : []
  if (entries.length === 0) {
    return apiErr.message
  }
  const details = entries.map(([field, msg]) => `${field}: ${msg}`).join(' · ')
  return `${apiErr.message} (${details})`
}

export function isAmbiguousWriteError(err: unknown): boolean {
  const status = normalizeApiError(err).status
  return status === 0 || status === 502 || status === 504
}

export function resolveAdjustTarget(rows: InventorySku[] | undefined, variantId: number | null): InventorySku | null {
  if (!rows || variantId === null) {
    return null
  }
  return rows.find(row => row.variantId === variantId) ?? null
}

/**
 * Giữ giá trị đã chọn nếu vẫn hợp lệ sau refetch; KHÔNG tự chọn phần tử index 0
 * để tránh nhập nhầm nhà cung cấp hoặc SKU khi danh sách load muộn hoặc đổi thứ tự.
 */
export function buildImportSelectionState(
  suppliers: Supplier[],
  inventoryRows: InventorySku[],
  selectedSupplierId: string,
  lines: ImportDraftLine[],
): { supplierId: string; lines: ImportDraftLine[] } {
  const activeSupplierIds = new Set(suppliers.filter(s => s.active).map(s => String(s.id)))
  const validVariantIds = new Set(inventoryRows.map(r => String(r.variantId)))

  const nextSupplierId = activeSupplierIds.has(selectedSupplierId) ? selectedSupplierId : ''
  const nextLines = lines.map(line => ({
    ...line,
    variantId: validVariantIds.has(line.variantId) ? line.variantId : '',
  }))

  return { supplierId: nextSupplierId, lines: nextLines }
}

export function inventoryQueryScope(isMock: boolean, storeVersion: number): string | number {
  return isMock ? storeVersion : 'real'
}

export const inventoryQueryKeys = {
  inventory: (scope: string | number) => ['admin', 'inventory', scope] as const,
  movements: (scope: string | number, filter?: MovementFilter) =>
    ['admin', 'movements', scope, filter ?? {}] as const,
  suppliers: (scope: string | number) => ['admin', 'suppliers', scope] as const,
  allInventoryRoot: ['admin', 'inventory'] as const,
  allMovementsRoot: ['admin', 'movements'] as const,
  allSuppliersRoot: ['admin', 'suppliers'] as const,
  catalogRoot: ['catalog'] as const,
  adminProductsRoot: ['admin', 'products'] as const,
  adminProductRoot: ['admin', 'product'] as const,
}
