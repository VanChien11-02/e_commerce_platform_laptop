import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore, type VoucherPreviewResult } from '../../shared/mock/mockStore'
import type { Voucher } from './types'

export async function checkVoucherPreview(code: string, userId: number, subtotal: number): Promise<VoucherPreviewResult> {
  if (isModuleMockEnabled('voucher')) {
    return mockStore.previewVoucher(code, userId, subtotal)
  }
  const res = await httpClient.post<VoucherPreviewResult>('/vouchers/preview', { code, subtotal })
  return res.data
}

export async function saveAdminVoucher(adminId: number, payload: Omit<Voucher, 'id'> & { id?: number }): Promise<Voucher> {
  if (isModuleMockEnabled('voucher')) {
    return mockStore.upsertVoucher(adminId, payload)
  }
  if (payload.id) {
    const res = await httpClient.put<Voucher>(`/admin/vouchers/${payload.id}`, payload)
    return res.data
  }
  const res = await httpClient.post<Voucher>('/admin/vouchers', payload)
  return res.data
}

export async function toggleAdminVoucherActive(adminId: number, voucherId: number): Promise<Voucher> {
  if (isModuleMockEnabled('voucher')) {
    return mockStore.toggleVoucherActive(adminId, voucherId)
  }
  const res = await httpClient.patch<Voucher>(`/admin/vouchers/${voucherId}/active`)
  return res.data
}
