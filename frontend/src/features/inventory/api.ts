import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { StockMovement as MockStockMovement, Supplier as MockSupplier } from '../../shared/mock/types'
import type {
  ImportStockBatchInput,
  ImportStockBatchResponse,
  InventorySku,
  MovementFilter,
  SaveSupplierInput,
  StockMovement,
  Supplier,
} from './types'

function blankToNull(value: string | null | undefined): string | null {
  if (value === null || value === undefined) return null
  const trimmed = value.trim()
  return trimmed ? trimmed : null
}

function normalizeCode(value: string): string {
  return value.trim().toUpperCase()
}

export function toSaveSupplierPayload(input: SaveSupplierInput): SaveSupplierInput {
  return {
    code: normalizeCode(input.code),
    name: input.name.trim(),
    phone: blankToNull(input.phone),
    email: blankToNull(input.email),
    address: blankToNull(input.address),
    active: input.active,
  }
}

export function toImportStockBatchPayload(input: ImportStockBatchInput) {
  return {
    supplierId: input.supplierId,
    referenceCode: normalizeCode(input.referenceCode),
    lines: input.lines.map(line => ({
      variantId: line.variantId,
      quantity: line.quantity,
      unitCost: line.unitCost,
    })),
    note: blankToNull(input.note),
  }
}

function mapMockSupplier(s: MockSupplier): Supplier {
  return {
    id: s.id,
    code: s.code,
    name: s.name,
    phone: blankToNull(s.contactPhone),
    email: blankToNull(s.contactEmail),
    address: null,
    active: s.active,
  }
}

function mapMockMovement(m: MockStockMovement): StockMovement {
  const suppliers = mockStore.getState().suppliers
  const supplierCode = m.supplierId ? (suppliers.find(s => s.id === m.supplierId)?.code ?? null) : null
  return {
    id: m.id,
    variantId: m.variantId,
    sku: m.sku,
    kind: m.kind,
    delta: m.delta,
    damagedQty: m.damagedQty,
    supplierId: m.supplierId,
    supplierCode,
    referenceCode: m.referenceCode,
    unitCost: m.unitCost,
    orderId: m.orderId,
    reason: blankToNull(m.reason),
    actorId: m.actorId,
    actorName: blankToNull(m.actorName),
    createdAt: m.createdAt,
  }
}

export async function fetchAdminInventory(): Promise<InventorySku[]> {
  if (isModuleMockEnabled('inventory')) {
    const state = mockStore.getState()
    return mockStore.getAllSkuInventory().map(inv => {
      const variant = state.variants.find(v => v.id === inv.variantId)
      const product = variant ? state.products.find(p => p.id === variant.productId) : undefined
      return {
        variantId: inv.variantId,
        productId: variant?.productId ?? 0,
        productName: product?.name ?? '',
        sku: inv.sku,
        configuration: variant ? mockStore.formatVariantConfig(variant) : '',
        active: variant?.active ?? false,
        onHand: inv.onHand,
        temporaryQty: inv.temporaryQty,
        confirmedQty: inv.confirmedQty,
        availableQty: inv.availableQty,
      }
    })
  }
  const res = await httpClient.get<InventorySku[]>('/admin/inventory')
  return res.data
}

export async function fetchAdminMovements(filter?: MovementFilter): Promise<StockMovement[]> {
  if (isModuleMockEnabled('inventory')) {
    const normalizedRef = blankToNull(filter?.referenceCode)?.toUpperCase()
    return mockStore
      .getState()
      .stockMovements.filter(m => {
        if (filter?.variantId !== undefined && m.variantId !== filter.variantId) return false
        if (filter?.kind && m.kind !== filter.kind) return false
        if (normalizedRef && m.referenceCode?.toUpperCase() !== normalizedRef) return false
        return true
      })
      .map(mapMockMovement)
  }

  const params: Record<string, string | number> = {}
  if (filter?.variantId !== undefined) params.variantId = filter.variantId
  if (filter?.kind) params.kind = filter.kind
  const normalizedRef = blankToNull(filter?.referenceCode)?.toUpperCase()
  if (normalizedRef) params.referenceCode = normalizedRef

  const res = await httpClient.get<StockMovement[]>(
    '/admin/inventory/movements',
    Object.keys(params).length > 0 ? { params } : undefined,
  )
  return res.data
}

export async function fetchAdminSuppliers(): Promise<Supplier[]> {
  if (isModuleMockEnabled('inventory')) {
    return mockStore.getState().suppliers.map(mapMockSupplier)
  }
  const res = await httpClient.get<Supplier[]>('/admin/suppliers')
  return res.data
}

export async function importStockBatchAction(
  adminId: number,
  input: ImportStockBatchInput,
): Promise<ImportStockBatchResponse> {
  const payload = toImportStockBatchPayload(input)
  if (isModuleMockEnabled('inventory')) {
    const movements = mockStore.importStockBatch(adminId, {
      supplierId: payload.supplierId,
      referenceCode: payload.referenceCode,
      lines: payload.lines,
      note: payload.note ?? undefined,
    })
    return {
      referenceCode: payload.referenceCode,
      supplierId: payload.supplierId,
      replayed: false,
      movements: movements.map(mapMockMovement),
    }
  }
  const res = await httpClient.post<ImportStockBatchResponse>('/admin/inventory/imports', payload)
  return res.data
}

export async function adjustStockAction(
  adminId: number,
  variantId: number,
  delta: number,
  reason: string,
): Promise<StockMovement> {
  const trimmedReason = reason.trim()
  if (isModuleMockEnabled('inventory')) {
    return mapMockMovement(mockStore.adjustStock(adminId, variantId, delta, trimmedReason))
  }
  const res = await httpClient.post<StockMovement>('/admin/inventory/adjustments', {
    variantId,
    delta,
    reason: trimmedReason,
  })
  return res.data
}

export async function saveAdminSupplierAction(
  adminId: number,
  input: SaveSupplierInput & { id?: number },
): Promise<Supplier> {
  const payload = toSaveSupplierPayload(input)
  if (isModuleMockEnabled('inventory')) {
    const saved = mockStore.upsertSupplier(adminId, {
      id: input.id,
      code: payload.code,
      name: payload.name,
      contactPhone: payload.phone ?? '',
      contactEmail: payload.email ?? '',
      active: payload.active,
    })
    return mapMockSupplier(saved)
  }
  if (input.id !== undefined) {
    const res = await httpClient.put<Supplier>(`/admin/suppliers/${input.id}`, payload)
    return res.data
  }
  const res = await httpClient.post<Supplier>('/admin/suppliers', payload)
  return res.data
}

export async function toggleAdminSupplierAction(
  adminId: number,
  supplierId: number,
  active: boolean,
): Promise<Supplier> {
  if (isModuleMockEnabled('inventory')) {
    const existing = mockStore.getState().suppliers.find(s => s.id === supplierId)
    if (existing && existing.active === active) {
      return mapMockSupplier(existing)
    }
    return mapMockSupplier(mockStore.toggleSupplierActive(adminId, supplierId))
  }
  const res = await httpClient.patch<Supplier>(`/admin/suppliers/${supplierId}/active`, { active })
  return res.data
}
