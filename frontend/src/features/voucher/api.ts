import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { AppApiError, httpClient } from '../../shared/api/httpClient'
import { mockStore, type VoucherPreviewResult } from '../../shared/mock/mockStore'
import type { AdminVoucher, AdminVoucherResponse, SaveVoucherPayload, Voucher } from './types'

export async function checkVoucherPreview(code: string, userId: number, subtotal: number): Promise<VoucherPreviewResult> {
  if (isModuleMockEnabled('voucher')) {
    return mockStore.previewVoucher(code, userId, subtotal)
  }
  const res = await httpClient.post<VoucherPreviewResult>('/vouchers/preview', { code, subtotal })
  return res.data
}

function adminView(voucher: Voucher): AdminVoucher {
  return { ...voucher, usageCount: mockStore.countVoucherUsage(voucher.id) }
}

function fromApi(voucher: AdminVoucherResponse): AdminVoucher {
  return { ...voucher, title: `Mã ưu đãi ${voucher.code}` }
}

export async function listAdminVouchers(): Promise<AdminVoucher[]> {
  if (isModuleMockEnabled('voucher')) return [...mockStore.getState().vouchers].sort((a, b) => b.id - a.id).map(adminView)
  const res = await httpClient.get<AdminVoucherResponse[]>('/admin/vouchers')
  return res.data.map(fromApi)
}

export async function saveAdminVoucher(adminId: number, payload: SaveVoucherPayload & { id?: number }): Promise<AdminVoucher> {
  const data: SaveVoucherPayload = {
    code: payload.code, discountType: payload.discountType, discountValue: payload.discountValue,
    maxDiscount: payload.maxDiscount, minOrderSubtotal: payload.minOrderSubtotal,
    usageLimit: payload.usageLimit, usageLimitPerUser: payload.usageLimitPerUser,
    startsAt: payload.startsAt, endsAt: payload.endsAt, active: payload.active,
  }
  if (isModuleMockEnabled('voucher')) {
    try {
      return adminView(mockStore.upsertVoucher(adminId, { ...data, id: payload.id, title: `Mã ưu đãi ${data.code}` }))
    } catch (failure) {
      if (failure instanceof AppApiError && failure.code === 'VOUCHER_EXISTS') {
        throw new AppApiError({ status: 409, code: 'VOUCHER_CODE_EXISTS', message: failure.message,
          fieldErrors: { code: failure.message } })
      }
      throw failure
    }
  }
  if (payload.id != null) {
    const res = await httpClient.put<AdminVoucherResponse>(`/admin/vouchers/${payload.id}`, data)
    return fromApi(res.data)
  }
  const res = await httpClient.post<AdminVoucherResponse>('/admin/vouchers', data)
  return fromApi(res.data)
}

export async function setAdminVoucherActive(adminId: number, voucherId: number, active: boolean): Promise<AdminVoucher> {
  if (isModuleMockEnabled('voucher')) {
    const voucher = mockStore.getState().vouchers.find(v => v.id === voucherId)
    if (!voucher) throw new Error('Không tìm thấy voucher.')
    return adminView(mockStore.upsertVoucher(adminId, { ...voucher, active }))
  }
  const res = await httpClient.patch<AdminVoucherResponse>(`/admin/vouchers/${voucherId}/active`, { active })
  return fromApi(res.data)
}
