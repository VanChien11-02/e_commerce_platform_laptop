import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore, type ImportBatchLine } from '../../shared/mock/mockStore'
import type { StockMovement, Supplier } from './types'

export async function importStockBatchAction(
  adminId: number,
  input: { supplierId: number; referenceCode: string; lines: ImportBatchLine[]; note?: string },
): Promise<StockMovement[]> {
  if (isModuleMockEnabled('inventory')) {
    return mockStore.importStockBatch(adminId, input)
  }
  const res = await httpClient.post<StockMovement[]>('/admin/inventory/imports', input)
  return res.data
}

export async function adjustStockAction(
  adminId: number,
  variantId: number,
  delta: number,
  reason: string,
): Promise<StockMovement> {
  if (isModuleMockEnabled('inventory')) {
    return mockStore.adjustStock(adminId, variantId, delta, reason)
  }
  const res = await httpClient.post<StockMovement>('/admin/inventory/adjustments', { variantId, delta, reason })
  return res.data
}

export async function saveAdminSupplierAction(
  adminId: number,
  input: Omit<Supplier, 'id'> & { id?: number },
): Promise<Supplier> {
  if (isModuleMockEnabled('inventory')) {
    return mockStore.upsertSupplier(adminId, input)
  }
  if (input.id) {
    const res = await httpClient.put<Supplier>(`/admin/suppliers/${input.id}`, input)
    return res.data
  }
  const res = await httpClient.post<Supplier>('/admin/suppliers', input)
  return res.data
}

export async function toggleAdminSupplierAction(adminId: number, supplierId: number): Promise<Supplier> {
  if (isModuleMockEnabled('inventory')) {
    return mockStore.toggleSupplierActive(adminId, supplierId)
  }
  const res = await httpClient.patch<Supplier>(`/admin/suppliers/${supplierId}/active`)
  return res.data
}
