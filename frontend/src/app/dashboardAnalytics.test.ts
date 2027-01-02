import { describe, expect, it } from 'vitest'
import type { StockMovement } from '../features/inventory/types'
import type { Order } from '../features/order/types'
import type { AdminVoucher } from '../features/voucher/types'
import {
  buildBusinessAnalyticsCsv,
  buildWeightedUnitCostMap,
  computeDashboardAnalytics,
} from './dashboardAnalytics'

function makeOrder(overrides: Partial<Order>): Order {
  return {
    id: 1,
    orderCode: 'DH-001',
    userId: 1,
    requestKey: 'req-1',
    recipientName: 'Khách A',
    recipientPhone: '0901000111',
    shippingAddress: 'TP.HCM',
    paymentMethod: 'COD',
    status: 'DELIVERED',
    paymentStatus: 'PAID',
    voucherId: null,
    voucherCode: null,
    subtotal: 17_900_000,
    discountAmount: 0,
    shippingFee: 0,
    totalDue: 17_900_000,
    transferCode: null,
    payBy: null,
    holdUntil: null,
    reportedAt: null,
    shippingTrackingCode: null,
    cancelReason: null,
    failureReason: null,
    deliveredAt: '2027-01-02T04:00:00Z',
    createdAt: '2027-01-01T04:00:00Z',
    items: [
      {
        id: 1,
        orderId: 1,
        variantId: 10,
        productId: 1,
        sku: 'A15-32',
        productName: 'Dell A15 Gen 13',
        configuration: 'Core i5 / 32GB',
        unitPrice: 17_900_000,
        quantity: 1,
        lineTotal: 17_900_000,
        warrantyMonths: 12,
      },
    ],
    history: [],
    ...overrides,
  }
}

function makeImport(sku: string, delta: number, unitCost: number): StockMovement {
  return {
    id: 1,
    variantId: 10,
    sku,
    kind: 'IMPORT',
    delta,
    damagedQty: 0,
    supplierId: 1,
    supplierCode: 'NCC-DIGI',
    referenceCode: 'DEMO-INIT-01',
    unitCost,
    orderId: null,
    reason: null,
    actorId: 1,
    actorName: 'Admin',
    createdAt: '2027-01-01T00:00:00Z',
  }
}

describe('dashboardAnalytics', () => {
  it('tính giá vốn bình quân gia quyền từ nhiều lô IMPORT cùng SKU', () => {
    const map = buildWeightedUnitCostMap([
      makeImport('A15-32', 2, 16_000_000),
      makeImport('A15-32', 1, 17_500_000),
      { ...makeImport('A15-32', -1, 0), kind: 'EXPORT', unitCost: null },
    ])
    // (2*16,000,000 + 1*17,500,000) / 3 = 16,500,000
    expect(map.get('A15-32')).toBe(16_500_000)
  })

  it('tính đúng doanh thu, tỷ lệ voucher LAP300 và biên lợi nhuận gộp theo kỳ', () => {
    const orders: Order[] = [
      makeOrder({
        id: 1,
        orderCode: 'DH-LAP',
        voucherId: 5,
        voucherCode: 'LAP300',
        subtotal: 17_900_000,
        discountAmount: 300_000,
        totalDue: 17_600_000,
        createdAt: '2027-01-01T03:00:00Z',
        deliveredAt: '2027-01-01T09:00:00Z',
      }),
      makeOrder({
        id: 2,
        orderCode: 'DH-NORMAL',
        subtotal: 19_900_000,
        discountAmount: 0,
        totalDue: 19_900_000,
        createdAt: '2027-01-02T03:00:00Z',
        deliveredAt: '2027-01-02T08:00:00Z',
        items: [
          {
            id: 2,
            orderId: 2,
            variantId: 20,
            productId: 2,
            sku: 'B14-32',
            productName: 'Lenovo B14 Pro',
            configuration: 'Ryzen 7 / 32GB',
            unitPrice: 19_900_000,
            quantity: 1,
            lineTotal: 19_900_000,
            warrantyMonths: 12,
          },
        ],
      }),
      makeOrder({
        id: 3,
        orderCode: 'DH-PENDING',
        status: 'PENDING',
        paymentStatus: 'UNPAID',
        deliveredAt: null,
        createdAt: '2027-01-02T10:00:00Z',
      }),
    ]

    const movements = [
      makeImport('A15-32', 2, 16_800_000),
      makeImport('B14-32', 3, 18_400_000),
    ]

    const vouchers: AdminVoucher[] = [
      {
        id: 5,
        code: 'LAP300',
        title: 'Mã ưu đãi LAP300',
        discountType: 'FIXED',
        discountValue: 300_000,
        maxDiscount: null,
        minOrderSubtotal: 15_000_000,
        usageLimit: 100,
        usageLimitPerUser: 5,
        usageCount: 12,
        startsAt: '2026-01-01T00:00:00Z',
        endsAt: '2028-12-31T23:59:59Z',
        active: true,
      },
    ]

    const result = computeDashboardAnalytics(orders, movements, vouchers, '7d', new Date('2027-01-02T11:00:00Z'))

    // Doanh thu hàng = 17.9tr + 19.9tr = 37.8tr; giảm giá = 300k; doanh thu thuần = 37.5tr
    // Giá vốn = 16.8tr + 18.4tr = 35.2tr -> Lãi gộp = 2.3tr
    expect(result.margin.deliveredOrderCount).toBe(2)
    expect(result.margin.goodsRevenue).toBe(37_800_000)
    expect(result.margin.voucherDiscount).toBe(300_000)
    expect(result.margin.netGoodsRevenue).toBe(37_500_000)
    expect(result.margin.estimatedCogs).toBe(35_200_000)
    expect(result.margin.grossProfit).toBe(2_300_000)
    expect(result.margin.grossMarginPct).toBe(6.1)
    expect(result.margin.missingCostSkus).toEqual([])

    // LAP300: 12/100 = 12%, 1/2 đơn giao thành công = 50%
    expect(result.lap300.usageCount).toBe(12)
    expect(result.lap300.usageRatePct).toBe(12)
    expect(result.lap300.orderAdoptionPct).toBe(50)
    expect(result.lap300.avgGrossProfitWithCode).toBe(800_000)
    expect(result.lap300.avgGrossProfitWithoutCode).toBe(1_500_000)

    // 7d series luôn có đủ 7 ngày liên tiếp
    expect(result.dailySeries).toHaveLength(7)
    const jan2 = result.dailySeries.find(d => d.dateKey === '2027-01-02')
    expect(jan2?.totalOrders).toBe(2)
    expect(jan2?.deliveredOrders).toBe(1)
    expect(jan2?.netGoodsRevenue).toBe(19_900_000)
  })

  it('báo rõ SKU thiếu giá vốn và không chia cho 0 khi rỗng', () => {
    const empty = computeDashboardAnalytics([], [], [], 'all', new Date('2027-01-02T11:00:00Z'))
    expect(empty.margin.grossMarginPct).toBeNull()
    expect(empty.lap300.orderAdoptionPct).toBe(0)
    expect(empty.dailySeries).toEqual([])

    const missing = computeDashboardAnalytics(
      [makeOrder({ orderCode: 'DH-NOCOST' })],
      [],
      [],
      'all',
      new Date('2027-01-02T11:00:00Z'),
    )
    expect(missing.margin.missingCostSkus).toEqual(['A15-32'])
    expect(missing.margin.coveredUnits).toBe(0)
    expect(missing.margin.totalUnits).toBe(1)
  })

  it('xuất CSV có UTF-8 BOM, định dạng chuẩn và vô hiệu hóa formula injection', () => {
    const analytics = computeDashboardAnalytics(
      [makeOrder({ orderCode: '=SUM(A1:A2)', voucherCode: 'LAP300', discountAmount: 300_000, totalDue: 17_600_000 })],
      [makeImport('A15-32', 1, 16_800_000)],
      [],
      'all',
      new Date('2027-01-02T11:00:00Z'),
    )
    const csv = buildBusinessAnalyticsCsv(analytics)
    expect(csv.startsWith('\uFEFF')).toBe(true)
    expect(csv).toContain("'=SUM(A1:A2)")
    expect(csv).toContain('BÁO CÁO HIỆU QUẢ KINH DOANH LAPTOP STORE')
    expect(csv).toContain('17600000')
    expect(csv).toContain('800000')
  })
})
