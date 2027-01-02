import type { StockMovement } from '../features/inventory/types'
import type { Order } from '../features/order/types'
import type { AdminVoucher } from '../features/voucher/types'

export type AnalyticsPeriod = '7d' | '30d' | 'all'

export interface DailyRevenuePoint {
  dateKey: string
  label: string
  totalOrders: number
  deliveredOrders: number
  goodsRevenue: number
  discountTotal: number
  netGoodsRevenue: number
  estimatedCogs: number
  grossProfit: number
}

export interface VoucherAnalytics {
  code: string
  usageCount: number
  usageLimit: number | null
  usageRatePct: number | null
  deliveredOrdersWithCode: number
  deliveredOrdersWithoutCode: number
  orderAdoptionPct: number
  totalDiscountGiven: number
  avgNetRevenueWithCode: number
  avgNetRevenueWithoutCode: number
  avgGrossProfitWithCode: number
  avgGrossProfitWithoutCode: number
}

export interface MarginAnalytics {
  deliveredOrderCount: number
  goodsRevenue: number
  voucherDiscount: number
  netGoodsRevenue: number
  estimatedCogs: number
  grossProfit: number
  grossMarginPct: number | null
  missingCostSkus: string[]
  coveredUnits: number
  totalUnits: number
}

export interface DeliveredOrderEconomics {
  orderCode: string
  deliveredDateKey: string
  paymentMethod: string
  voucherCode: string
  goodsRevenue: number
  discountAmount: number
  shippingFee: number
  totalDue: number
  estimatedCogs: number
  grossProfit: number
  missingCostSkus: string[]
}

export interface DashboardAnalyticsResult {
  period: AnalyticsPeriod
  filteredOrders: Order[]
  deliveredOrders: Order[]
  dailySeries: DailyRevenuePoint[]
  lap300: VoucherAnalytics
  margin: MarginAnalytics
  deliveredDetails: DeliveredOrderEconomics[]
}

const VN_DATE_FORMAT = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Ho_Chi_Minh',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

const DAY_MS = 24 * 60 * 60 * 1000

export function toVnDateKey(iso: string | null | undefined): string | null {
  if (!iso) return null
  const parsed = new Date(iso)
  if (Number.isNaN(parsed.getTime())) return null
  return VN_DATE_FORMAT.format(parsed)
}

function formatShortDateLabel(dateKey: string): string {
  const parts = dateKey.split('-')
  if (parts.length !== 3) return dateKey
  return `${parts[2]}/${parts[1]}`
}

function normalizeSku(sku: string | null | undefined): string {
  return (sku ?? '').trim().toUpperCase()
}

export function buildWeightedUnitCostMap(movements: StockMovement[]): Map<string, number> {
  const acc = new Map<string, { qty: number; totalCost: number }>()
  for (const m of movements) {
    if (m.kind !== 'IMPORT' || m.delta <= 0 || m.unitCost == null || m.unitCost < 0) continue
    const skuKey = normalizeSku(m.sku)
    if (!skuKey) continue
    const prev = acc.get(skuKey) ?? { qty: 0, totalCost: 0 }
    prev.qty += m.delta
    prev.totalCost += m.delta * m.unitCost
    acc.set(skuKey, prev)
  }
  const result = new Map<string, number>()
  for (const [sku, entry] of acc.entries()) {
    if (entry.qty > 0) {
      result.set(sku, Math.round(entry.totalCost / entry.qty))
    }
  }
  return result
}

function orderSubtotal(order: Order): number {
  if (typeof order.subtotal === 'number' && Number.isFinite(order.subtotal)) return order.subtotal
  return typeof order.totalDue === 'number' && Number.isFinite(order.totalDue) ? order.totalDue : 0
}

function orderDiscount(order: Order): number {
  if (typeof order.discountAmount === 'number' && Number.isFinite(order.discountAmount)) return order.discountAmount
  return 0
}

function orderShippingFee(order: Order): number {
  if (typeof order.shippingFee === 'number' && Number.isFinite(order.shippingFee)) return order.shippingFee
  return 0
}

function buildRecentDateKeys(days: number, now: Date): string[] {
  const keys: string[] = []
  for (let offset = days - 1; offset >= 0; offset -= 1) {
    const key = VN_DATE_FORMAT.format(new Date(now.getTime() - offset * DAY_MS))
    if (keys.at(-1) !== key) keys.push(key)
  }
  return keys
}

function orderTimestampForFilter(order: Order): string | null {
  if (order.status === 'DELIVERED') return order.deliveredAt ?? order.createdAt ?? null
  return order.createdAt ?? order.deliveredAt ?? null
}

function round1(value: number): number {
  return Math.round(value * 10) / 10
}

export function computeDashboardAnalytics(
  orders: Order[],
  movements: StockMovement[],
  vouchers: AdminVoucher[],
  period: AnalyticsPeriod,
  now: Date = new Date(),
): DashboardAnalyticsResult {
  const unitCostBySku = buildWeightedUnitCostMap(movements)
  const fixedDateKeys =
    period === '7d' ? buildRecentDateKeys(7, now) : period === '30d' ? buildRecentDateKeys(30, now) : null
  const minDateKey = fixedDateKeys ? fixedDateKeys[0] : null
  const maxDateKey = fixedDateKeys ? fixedDateKeys[fixedDateKeys.length - 1] : null

  const filteredOrders = orders.filter(order => {
    if (!minDateKey || !maxDateKey) return true
    const key = toVnDateKey(orderTimestampForFilter(order))
    if (!key) return false
    return key >= minDateKey && key <= maxDateKey
  })

  const deliveredOrders = filteredOrders.filter(o => o.status === 'DELIVERED')

  // Daily series buckets
  const bucketMap = new Map<string, DailyRevenuePoint>()
  const ensureBucket = (dateKey: string): DailyRevenuePoint => {
    let bucket = bucketMap.get(dateKey)
    if (!bucket) {
      bucket = {
        dateKey,
        label: formatShortDateLabel(dateKey),
        totalOrders: 0,
        deliveredOrders: 0,
        goodsRevenue: 0,
        discountTotal: 0,
        netGoodsRevenue: 0,
        estimatedCogs: 0,
        grossProfit: 0,
      }
      bucketMap.set(dateKey, bucket)
    }
    return bucket
  }

  if (fixedDateKeys) {
    for (const key of fixedDateKeys) ensureBucket(key)
  }

  for (const order of filteredOrders) {
    const orderKey = toVnDateKey(order.createdAt ?? order.deliveredAt)
    if (orderKey && (!minDateKey || (orderKey >= minDateKey && orderKey <= maxDateKey!))) {
      ensureBucket(orderKey).totalOrders += 1
    }
  }

  let goodsRevenue = 0
  let voucherDiscount = 0
  let estimatedCogs = 0
  let coveredUnits = 0
  let totalUnits = 0
  const missingCostSet = new Set<string>()
  const deliveredDetails: DeliveredOrderEconomics[] = []

  let withLapCount = 0
  let withoutLapCount = 0
  let withLapNetRevenue = 0
  let withoutLapNetRevenue = 0
  let withLapGrossProfit = 0
  let withoutLapGrossProfit = 0
  let lapTotalDiscount = 0

  for (const order of deliveredOrders) {
    const sub = orderSubtotal(order)
    const disc = orderDiscount(order)
    const ship = orderShippingFee(order)
    const net = Math.max(0, sub - disc)

    let orderCogs = 0
    const orderMissing = new Set<string>()
    for (const item of order.items ?? []) {
      const qty = Math.max(0, item.quantity ?? 0)
      totalUnits += qty
      const skuKey = normalizeSku(item.sku)
      const unitCost = unitCostBySku.get(skuKey)
      if (unitCost !== undefined) {
        coveredUnits += qty
        orderCogs += qty * unitCost
      } else if (skuKey) {
        missingCostSet.add(skuKey)
        orderMissing.add(skuKey)
      }
    }

    const orderProfit = net - orderCogs
    goodsRevenue += sub
    voucherDiscount += disc
    estimatedCogs += orderCogs

    const deliveredKey = toVnDateKey(order.deliveredAt ?? order.createdAt)
    if (deliveredKey && (!minDateKey || (deliveredKey >= minDateKey && deliveredKey <= maxDateKey!))) {
      const bucket = ensureBucket(deliveredKey)
      bucket.deliveredOrders += 1
      bucket.goodsRevenue += sub
      bucket.discountTotal += disc
      bucket.netGoodsRevenue += net
      bucket.estimatedCogs += orderCogs
      bucket.grossProfit += orderProfit
    }

    const code = (order.voucherCode ?? '').trim().toUpperCase()
    if (code === 'LAP300') {
      withLapCount += 1
      withLapNetRevenue += net
      withLapGrossProfit += orderProfit
      lapTotalDiscount += disc
    } else {
      withoutLapCount += 1
      withoutLapNetRevenue += net
      withoutLapGrossProfit += orderProfit
    }

    deliveredDetails.push({
      orderCode: order.orderCode,
      deliveredDateKey: deliveredKey ?? '—',
      paymentMethod: order.paymentMethod,
      voucherCode: code || '—',
      goodsRevenue: sub,
      discountAmount: disc,
      shippingFee: ship,
      totalDue: order.totalDue,
      estimatedCogs: orderCogs,
      grossProfit: orderProfit,
      missingCostSkus: Array.from(orderMissing).sort(),
    })
  }

  const netGoodsRevenue = Math.max(0, goodsRevenue - voucherDiscount)
  const grossProfit = netGoodsRevenue - estimatedCogs
  const grossMarginPct = netGoodsRevenue > 0 ? round1((grossProfit / netGoodsRevenue) * 100) : null

  const lapVoucher = vouchers.find(v => v.code.trim().toUpperCase() === 'LAP300')
  const fallbackLapUsage = orders.filter(
    o =>
      (o.voucherCode ?? '').trim().toUpperCase() === 'LAP300' &&
      o.status !== 'CANCELLED' &&
      o.status !== 'RETURNED',
  ).length
  const usageCount = lapVoucher ? lapVoucher.usageCount : fallbackLapUsage
  const usageLimit = lapVoucher ? lapVoucher.usageLimit : null
  const usageRatePct =
    usageLimit != null && usageLimit > 0 ? Math.min(100, round1((usageCount / usageLimit) * 100)) : null

  const deliveredCount = deliveredOrders.length
  const orderAdoptionPct = deliveredCount > 0 ? round1((withLapCount / deliveredCount) * 100) : 0

  const dailySeries = Array.from(bucketMap.values()).sort((a, b) => a.dateKey.localeCompare(b.dateKey))
  deliveredDetails.sort((a, b) => b.deliveredDateKey.localeCompare(a.deliveredDateKey) || a.orderCode.localeCompare(b.orderCode))

  return {
    period,
    filteredOrders,
    deliveredOrders,
    dailySeries,
    lap300: {
      code: 'LAP300',
      usageCount,
      usageLimit,
      usageRatePct,
      deliveredOrdersWithCode: withLapCount,
      deliveredOrdersWithoutCode: withoutLapCount,
      orderAdoptionPct,
      totalDiscountGiven: lapTotalDiscount,
      avgNetRevenueWithCode: withLapCount > 0 ? Math.round(withLapNetRevenue / withLapCount) : 0,
      avgNetRevenueWithoutCode: withoutLapCount > 0 ? Math.round(withoutLapNetRevenue / withoutLapCount) : 0,
      avgGrossProfitWithCode: withLapCount > 0 ? Math.round(withLapGrossProfit / withLapCount) : 0,
      avgGrossProfitWithoutCode: withoutLapCount > 0 ? Math.round(withoutLapGrossProfit / withoutLapCount) : 0,
    },
    margin: {
      deliveredOrderCount: deliveredCount,
      goodsRevenue,
      voucherDiscount,
      netGoodsRevenue,
      estimatedCogs,
      grossProfit,
      grossMarginPct,
      missingCostSkus: Array.from(missingCostSet).sort(),
      coveredUnits,
      totalUnits,
    },
    deliveredDetails,
  }
}

function escapeCsvCell(value: string | number | null | undefined): string {
  if (value === null || value === undefined) return ''
  let text = String(value)
  if (/^[=+\-@\t\r]/.test(text) && typeof value === 'string') {
    text = `'${text}`
  }
  if (/[",\r\n]/.test(text)) {
    return `"${text.replace(/"/g, '""')}"`
  }
  return text
}

function csvRow(cells: Array<string | number | null | undefined>): string {
  return cells.map(escapeCsvCell).join(',')
}

const PERIOD_LABELS: Record<AnalyticsPeriod, string> = {
  '7d': '7 ngày gần nhất',
  '30d': '30 ngày gần nhất',
  all: 'Toàn thời gian',
}

export function buildBusinessAnalyticsCsv(analytics: DashboardAnalyticsResult): string {
  const lines: string[] = []
  lines.push(csvRow(['BÁO CÁO HIỆU QUẢ KINH DOANH LAPTOP STORE', PERIOD_LABELS[analytics.period]]))
  lines.push(csvRow(['Chỉ tiêu', 'Giá trị']))
  lines.push(csvRow(['Đơn giao thành công', analytics.margin.deliveredOrderCount]))
  lines.push(csvRow(['Doanh thu hàng (VND)', analytics.margin.goodsRevenue]))
  lines.push(csvRow(['Giảm giá voucher (VND)', analytics.margin.voucherDiscount]))
  lines.push(csvRow(['Doanh thu thuần hàng hóa (VND)', analytics.margin.netGoodsRevenue]))
  lines.push(csvRow(['Giá vốn ước tính từ lô IMPORT (VND)', analytics.margin.estimatedCogs]))
  lines.push(csvRow(['Lợi nhuận gộp ước tính (VND)', analytics.margin.grossProfit]))
  lines.push(
    csvRow([
      'Biên lợi nhuận gộp (%)',
      analytics.margin.grossMarginPct !== null ? `${analytics.margin.grossMarginPct}%` : 'Chưa đủ dữ liệu',
    ]),
  )
  lines.push(
    csvRow([
      'Tỷ lệ dùng voucher LAP300',
      analytics.lap300.usageLimit != null
        ? `${analytics.lap300.usageCount}/${analytics.lap300.usageLimit} (${analytics.lap300.usageRatePct ?? 0}%)`
        : `${analytics.lap300.usageCount} lượt`,
    ]),
  )
  lines.push(csvRow(['Tỷ lệ đơn giao áp mã LAP300 (%)', `${analytics.lap300.orderAdoptionPct}%`]))
  if (analytics.margin.missingCostSkus.length > 0) {
    lines.push(csvRow(['SKU thiếu giá vốn nhập kho', analytics.margin.missingCostSkus.join('; ')]))
  }

  lines.push('')
  lines.push(csvRow(['1. TỔNG HỢP DOANH THU & ĐƠN HÀNG THEO NGÀY']))
  lines.push(
    csvRow([
      'Ngày',
      'Tổng đơn tạo',
      'Đơn giao thành công',
      'Doanh thu hàng (VND)',
      'Giảm giá voucher (VND)',
      'Doanh thu thuần (VND)',
      'Giá vốn ước tính (VND)',
      'Lợi nhuận gộp (VND)',
    ]),
  )
  for (const point of analytics.dailySeries) {
    lines.push(
      csvRow([
        point.dateKey,
        point.totalOrders,
        point.deliveredOrders,
        point.goodsRevenue,
        point.discountTotal,
        point.netGoodsRevenue,
        point.estimatedCogs,
        point.grossProfit,
      ]),
    )
  }

  lines.push('')
  lines.push(csvRow(['2. CHI TIẾT ĐƠN GIAO THÀNH CÔNG']))
  lines.push(
    csvRow([
      'Mã đơn',
      'Ngày giao',
      'Phương thức',
      'Mã voucher',
      'Doanh thu hàng (VND)',
      'Giảm giá (VND)',
      'Phí giao (VND)',
      'Tổng thu (VND)',
      'Giá vốn ước tính (VND)',
      'Lợi nhuận gộp (VND)',
      'SKU thiếu giá vốn',
    ]),
  )
  for (const row of analytics.deliveredDetails) {
    lines.push(
      csvRow([
        row.orderCode,
        row.deliveredDateKey,
        row.paymentMethod,
        row.voucherCode,
        row.goodsRevenue,
        row.discountAmount,
        row.shippingFee,
        row.totalDue,
        row.estimatedCogs,
        row.grossProfit,
        row.missingCostSkus.join('; '),
      ]),
    )
  }

  return `\uFEFF${lines.join('\r\n')}`
}

export function triggerCsvDownload(csvContent: string, filename: string): void {
  if (typeof window === 'undefined' || typeof document === 'undefined') return
  const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}
