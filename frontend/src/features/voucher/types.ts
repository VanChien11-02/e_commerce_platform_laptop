export type { DiscountType, Voucher } from '../../shared/mock/types'
export type { VoucherPreviewResult } from '../../shared/mock/mockStore'

import type { Voucher } from '../../shared/mock/types'

export type SaveVoucherPayload = Omit<Voucher, 'id' | 'title'>
export type AdminVoucher = Voucher & { usageCount: number }
export type AdminVoucherResponse = Omit<AdminVoucher, 'title'>
