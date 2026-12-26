import { beforeEach, describe, expect, it } from 'vitest'
import { mockStore } from './mockStore'
import { computeWarrantyStatus } from '../utils/format'
import { isQrWindowOpen, setSimulatedClock, setSimulatedIso } from '../utils/vnClock'

describe('VN Clock & QR window rules', () => {
  beforeEach(() => {
    setSimulatedClock('10:00')
  })

  it('allows QR strictly between 08:00:00 and 20:29:59 Asia/Ho_Chi_Minh', () => {
    expect(isQrWindowOpen(new Date('2026-04-15T07:59:59+07:00'))).toBe(false)
    expect(isQrWindowOpen(new Date('2026-04-15T08:00:00+07:00'))).toBe(true)
    expect(isQrWindowOpen(new Date('2026-04-15T20:29:59+07:00'))).toBe(true)
    expect(isQrWindowOpen(new Date('2026-04-15T20:30:00+07:00'))).toBe(false)
    expect(isQrWindowOpen(new Date('2026-04-15T23:00:00+07:00'))).toBe(false)
  })
})

describe('mockStore business rules', () => {
  beforeEach(() => {
    setSimulatedClock('10:00')
    mockStore.reset()
  })

  it.each(['1234567', ' 123456😀\u00a0', '123456😀', 'ệ'.repeat(24) + 'x'])('rejects invalid new passwords (#%#)', invalid => {
    const account = { email: 'test@example.org', fullName: 'An', phone: '012345678' }
    expect(() => mockStore.register({ ...account, password: invalid })).toThrow(/72 byte UTF-8/)
    const password = ' 12345  😀 '
    const user = mockStore.register({ ...account, password })
    expect(() => mockStore.changePassword(user.id, password, invalid)).toThrow(/72 byte UTF-8/)
    const replacement = 'ệ'.repeat(24)
    expect(mockStore.login(user.email, password.trim()).id).toBe(user.id)
    mockStore.changePassword(user.id, password.trim(), ' ' + replacement + '\uFEFF')
    expect(mockStore.login(user.email, replacement).id).toBe(user.id)
  })

  it('checks the current password before rejecting reuse and allows a retry', () => {
    const user = mockStore.getState().users[0]
    const current = user.password
    const reuse = (input: string) => mockStore.changePassword(user.id, input, ' ' + current + '\u00a0')
    expect(() => reuse('wrong-password')).toThrow(expect.objectContaining({
      status: 400,
      code: 'WRONG_PASSWORD',
      fieldErrors: { currentPassword: expect.stringMatching(/mật khẩu hiện tại/i) },
    }))
    expect(() => reuse(current)).toThrow(expect.objectContaining({
      status: 400,
      code: 'PASSWORD_SAME_AS_CURRENT',
      fieldErrors: { newPassword: expect.stringMatching(/mật khẩu hiện tại/i) },
    }))
    expect(mockStore.login(user.email, current).id).toBe(user.id)
    mockStore.changePassword(user.id, current, ' replacement ')
    expect(mockStore.login(user.email, 'replacement').id).toBe(user.id)
  })

  it('checks legacy demo credentials exactly and keeps internal whitespace', () => {
    const customer = mockStore.getState().users[0]
    customer.password = ' ab  cd '
    expect(() => mockStore.login(customer.email, customer.password.trim())).toThrow()
    expect(mockStore.login(customer.email, customer.password).id).toBe(customer.id)
    mockStore.changePassword(customer.id, customer.password, ' 1234  56 ')
    expect(() => mockStore.login(customer.email, '1234 56')).toThrow()
    expect(mockStore.login(customer.email, '1234  56').id).toBe(customer.id)
  })

  it('stores deletion time only on customers, rejects their login and can restore them', () => {
    const { users, products } = mockStore.getState()
    const [customer, , admin] = users
    mockStore.setUserDeleted(admin.id, customer.id, true)
    expect(customer.deletedAt).toBeTruthy()
    expect(() => mockStore.login(customer.email, customer.password)).toThrow()
    expect(() => mockStore.setUserDeleted(admin.id, admin.id, true)).toThrow()
    mockStore.setUserDeleted(admin.id, customer.id, false)
    expect(mockStore.login(customer.email, ' ' + customer.password).deletedAt).toBeNull()
    expect(products[0].active).toBe(true)
  })

  it('filters strictly on a single in-stock SKU and never shows mismatched A16/A8 prices', () => {
    const ram32 = mockStore.filterCatalogProducts({ ramGb: 32 })
    const a15Match = ram32.find(item => item.product.slug === 'laptop-a15')
    expect(a15Match?.selectedVariant.sku).toBe('A32')
    expect(a15Match?.selectedVariant.price).toBe(17_900_000)

    const impossibleA15 = mockStore.filterCatalogProducts({ ramGb: 32, maxPrice: 17_000_000 })
    expect(impossibleA15).toHaveLength(0)

    const ram32Ssd1t = mockStore.filterCatalogProducts({ ramGb: 32, ssdGb: 1024 })
    expect(ram32Ssd1t.some(item => item.product.slug === 'laptop-a15')).toBe(false)
    expect(ram32Ssd1t.some(item => item.product.slug === 'laptop-b14' && item.selectedVariant.sku === 'B32')).toBe(true)
  })

  it('validates FIXED, PERCENTAGE with cap, and rejected voucher conditions', () => {
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    expect(mockStore.previewVoucher('LAP300', userA.id, 17_900_000)).toMatchObject({
      valid: true,
      discountAmount: 300_000,
    })
    expect(mockStore.previewVoucher('LAP300', userA.id, 14_000_000).valid).toBe(false)
    expect(mockStore.previewVoucher('SV10', userA.id, 17_900_000)).toMatchObject({
      valid: true,
      discountAmount: 500_000,
    })
    expect(mockStore.previewVoucher('HETLUOT', userA.id, 17_900_000).valid).toBe(false)
  })

  it('holds last A32 immediately for QR, blocks pending COD DH1041, and releases once on cancel', () => {
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    const admin = mockStore.getState().users.find(u => u.role === 'ADMIN')!
    const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')!
    const dh1041 = mockStore.getState().orders.find(o => o.orderCode === 'DH1041')!

    expect(mockStore.getSkuInventory(a32.id)).toMatchObject({ onHand: 1, temporaryQty: 0, confirmedQty: 0, availableQty: 1 })

    mockStore.addToCart(userA.id, a32.id, 1)
    const qrOrder = mockStore.placeOrder({
      userId: userA.id,
      requestKey: 'req-qr-a32-01',
      paymentMethod: 'QR',
      recipientName: userA.fullName,
      recipientPhone: userA.phone,
      shippingAddress: userA.address,
      voucherCode: 'LAP300',
    })

    expect(qrOrder.totalDue).toBe(17_600_000)
    expect(mockStore.getSkuInventory(a32.id)).toMatchObject({ onHand: 1, temporaryQty: 1, confirmedQty: 0, availableQty: 0 })

    expect(() => mockStore.confirmCodOrder(dh1041.id, admin.id)).toThrow(/A32|STOCK_UNAVAILABLE/)

    mockStore.cancelOrder(qrOrder.id, userA.id, 'Đổi ý trước khi chuyển')
    expect(mockStore.getSkuInventory(a32.id).availableQty).toBe(1)
    // Calling cancel a second time must not increase stock
    expect(() => mockStore.cancelOrder(qrOrder.id, userA.id, 'Hủy lặp')).toThrow()
    expect(mockStore.getSkuInventory(a32.id).availableQty).toBe(1)
  })

  it('returns existing order on repeated requestKey even after 20:30 QR cutoff', () => {
    setSimulatedIso('2026-04-15T20:29:00+07:00')
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')!
    mockStore.addToCart(userA.id, a32.id, 1)

    const first = mockStore.placeOrder({
      userId: userA.id,
      requestKey: 'req-idem-99',
      paymentMethod: 'QR',
      recipientName: userA.fullName,
      recipientPhone: userA.phone,
      shippingAddress: userA.address,
    })

    setSimulatedClock('20:31')
    const repeated = mockStore.placeOrder({
      userId: userA.id,
      requestKey: 'req-idem-99',
      paymentMethod: 'QR',
      recipientName: userA.fullName,
      recipientPhone: userA.phone,
      shippingAddress: userA.address,
    })

    expect(repeated.id).toBe(first.id)
    expect(mockStore.getState().orders.filter(o => o.requestKey === 'req-idem-99')).toHaveLength(1)
    expect(mockStore.getSkuInventory(a32.id).temporaryQty).toBe(1)
  })

  it('rejects QR approval after hold_until while still recording bank transaction and blocking duplicate bank_reference', () => {
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    const admin = mockStore.getState().users.find(u => u.role === 'ADMIN')!
    const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')!
    mockStore.addToCart(userA.id, a32.id, 1)

    const qrOrder = mockStore.placeOrder({
      userId: userA.id,
      requestKey: 'req-qr-late-1',
      paymentMethod: 'QR',
      recipientName: userA.fullName,
      recipientPhone: userA.phone,
      shippingAddress: userA.address,
      voucherCode: 'LAP300',
    })

    const tx = mockStore.recordBankTransaction(admin.id, {
      receivingAccount: 'VCB-1029384756',
      bankReference: 'BANK01',
      amount: 17_600_000,
      creditedAt: '2026-04-15T10:14:00+07:00',
      content: qrOrder.transferCode!,
    })

    expect(() =>
      mockStore.recordBankTransaction(admin.id, {
        receivingAccount: 'VCB-1029384756',
        bankReference: 'BANK01',
        amount: 17_600_000,
        creditedAt: '2026-04-15T10:15:00+07:00',
        content: qrOrder.transferCode!,
      }),
    ).toThrow(/trùng|BANK01/i)

    // Jump past 30m hold (10:31 > 10:30)
    setSimulatedClock('10:31')
    expect(() => mockStore.verifyQrOrderWithTransactions(qrOrder.id, [tx.id], admin.id)).toThrow(/hết hạn/i)
    const updatedOrder = mockStore.getOrderById(qrOrder.id, admin.id)
    expect(updatedOrder.status).toBe('CANCELLED')
    expect(mockStore.getState().bankTransactions.some(t => t.id === tx.id)).toBe(true)
  })

  it('preserves historical order snapshots after catalog price/warranty edits, enforces ownership, and blocks stock adjustment below held qty', () => {
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    const userB = mockStore.getState().users.find(u => u.email === 'tranthib@demo.vn')!
    const admin = mockStore.getState().users.find(u => u.role === 'ADMIN')!
    const a16 = mockStore.getState().variants.find(v => v.sku === 'A16')!
    const dh1040 = mockStore.getState().orders.find(o => o.orderCode === 'DH1040')!
    const originalPrice = dh1040.items[0].unitPrice
    const originalWarranty = dh1040.items[0].warrantyMonths

    mockStore.upsertVariant({ ...a16, listPrice: 19_500_000, salePrice: null, warrantyMonths: 24 })
    const afterEdit = mockStore.getOrderById(dh1040.id, userA.id)
    expect(afterEdit.items[0].unitPrice).toBe(originalPrice)
    expect(afterEdit.items[0].warrantyMonths).toBe(originalWarranty)

    expect(() => mockStore.getOrderById(dh1040.id, userB.id)).toThrow(/quyền|FORBIDDEN/i)

    // Confirm DH1041 (holds A32) then attempt negative adjustment below held qty
    const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')!
    const dh1041 = mockStore.getState().orders.find(o => o.orderCode === 'DH1041')!
    mockStore.confirmCodOrder(dh1041.id, admin.id)
    expect(() => mockStore.adjustStock(admin.id, a32.id, -1, 'Kiểm kê thiếu')).toThrow(/đang giữ/i)
  })

  it('rejects re-matching an already-verified or REFUNDED bank transaction without breaking refund lock', () => {
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    const admin = mockStore.getState().users.find(u => u.role === 'ADMIN')!
    const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')!
    mockStore.addToCart(userA.id, a32.id, 1)

    const qrOrder = mockStore.placeOrder({
      userId: userA.id,
      requestKey: 'req-rematch-lock',
      paymentMethod: 'QR',
      recipientName: userA.fullName,
      recipientPhone: userA.phone,
      shippingAddress: userA.address,
      voucherCode: 'LAP300',
    })

    const tx = mockStore.recordBankTransaction(admin.id, {
      receivingAccount: 'VCB-1029384756',
      bankReference: 'BANK-LOCK-1',
      amount: 17_600_000,
      creditedAt: '2026-04-15T10:10:00+07:00',
      content: qrOrder.transferCode!,
    })

    mockStore.verifyQrOrderWithTransactions(qrOrder.id, [tx.id], admin.id)
    mockStore.cancelOrder(qrOrder.id, admin.id, 'Hủy trước bàn giao')
    mockStore.markBankTransactionRefund(tx.id, admin.id, {
      status: 'REFUNDED',
      refundAmount: 17_600_000,
      refundReference: 'REF-LOCK-1',
    })

    expect(() => mockStore.verifyQrOrderWithTransactions(qrOrder.id, [tx.id], admin.id)).toThrow(/đã|khóa|hoàn/i)
    const after = mockStore.getState().bankTransactions.find(t => t.id === tx.id)!
    expect(after.refundStatus).toBe('REFUNDED')
    expect(after.refundReference).toBe('REF-LOCK-1')
  })

  it('flags prior partial QR payment as PENDING refund when order expires or is cancelled', () => {
    const userA = mockStore.getState().users.find(u => u.email === 'nguyenvana@demo.vn')!
    const admin = mockStore.getState().users.find(u => u.role === 'ADMIN')!
    const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')!
    mockStore.addToCart(userA.id, a32.id, 1)

    const qrOrder = mockStore.placeOrder({
      userId: userA.id,
      requestKey: 'req-partial-expire',
      paymentMethod: 'QR',
      recipientName: userA.fullName,
      recipientPhone: userA.phone,
      shippingAddress: userA.address,
      voucherCode: 'LAP300',
    })

    const partialTx = mockStore.recordBankTransaction(admin.id, {
      receivingAccount: 'VCB-1029384756',
      bankReference: 'BANK-PARTIAL-1',
      amount: 10_000_000,
      creditedAt: '2026-04-15T10:08:00+07:00',
      content: qrOrder.transferCode!,
    })

    expect(() => mockStore.verifyQrOrderWithTransactions(qrOrder.id, [partialTx.id], admin.id)).toThrow(/thiếu/i)
    expect(mockStore.getOrderById(qrOrder.id, admin.id).paymentStatus).toBe('REVIEW_REQUIRED')

    setSimulatedClock('10:31')
    mockStore.expireOverdueQrOrders()

    const txAfterExpire = mockStore.getState().bankTransactions.find(t => t.id === partialTx.id)!
    expect(txAfterExpire.refundStatus).toBe('PENDING')
    expect(txAfterExpire.refundAmount).toBe(10_000_000)
  })

  it('computes warranty expiry accurately in Asia/Ho_Chi_Minh including early-morning UTC boundary and month-end clamping', () => {
    const earlyMorning = computeWarrantyStatus(
      '2026-03-15T03:00:00+07:00',
      12,
      new Date('2027-03-15T20:00:00+07:00'),
    )
    expect(earlyMorning.active).toBe(true)
    expect(earlyMorning.expiresAt).toBe(new Date('2027-03-15T23:59:59+07:00').toISOString())

    const monthEnd = computeWarrantyStatus(
      '2026-01-31T10:00:00+07:00',
      1,
      new Date('2026-02-28T23:00:00+07:00'),
    )
    expect(monthEnd.active).toBe(true)
    expect(monthEnd.expiresAt).toBe(new Date('2026-02-28T23:59:59+07:00').toISOString())
  })
})
