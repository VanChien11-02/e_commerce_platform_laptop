import { useState } from 'react'
import { formatVnd } from '../shared/utils/format'
import type { DailyRevenuePoint } from './dashboardAnalytics'

function formatCompactMillions(amount: number): string {
  if (amount <= 0) return '0'
  if (amount >= 1_000_000) {
    const millions = amount / 1_000_000
    return `${millions % 1 === 0 ? millions.toFixed(0) : millions.toFixed(1)}tr`
  }
  return `${Math.round(amount / 1_000)}k`
}

export function RevenueOrdersChart({ series }: { series: DailyRevenuePoint[] }) {
  const [selectedDate, setSelectedDate] = useState<string | null>(null)

  const hasActivity = series.some(point => point.netGoodsRevenue > 0 || point.totalOrders > 0)
  if (series.length === 0 || !hasActivity) {
    return (
      <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50 px-4 py-8 text-center text-xs text-slate-500">
        Chưa có đơn hàng hoặc doanh thu trong khoảng thời gian này để vẽ biểu đồ.
      </div>
    )
  }

  // Giới hạn tối đa 14 điểm hiển thị rõ nhãn; nếu 30 ngày giữ toàn bộ nhưng thưa nhãn trục X.
  const width = 680
  const height = 220
  const padLeft = 52
  const padRight = 46
  const padTop = 18
  const padBottom = 34
  const plotW = width - padLeft - padRight
  const plotH = height - padTop - padBottom

  const maxRevenue = Math.max(1, ...series.map(p => p.netGoodsRevenue))
  const maxOrders = Math.max(1, ...series.map(p => p.totalOrders))
  const stepX = plotW / series.length
  const barWidth = Math.max(8, Math.min(34, stepX * 0.56))
  const labelStride = series.length > 14 ? Math.ceil(series.length / 8) : 1

  const revenueTicks = [0, 0.5, 1].map(ratio => ({
    value: Math.round(maxRevenue * ratio),
    y: padTop + plotH * (1 - ratio),
  }))

  const linePoints = series
    .map((point, idx) => {
      const cx = padLeft + idx * stepX + stepX / 2
      const cy = padTop + plotH - (point.totalOrders / maxOrders) * plotH
      return `${cx.toFixed(1)},${cy.toFixed(1)}`
    })
    .join(' ')

  const activePoint =
    series.find(p => p.dateKey === selectedDate) ??
    [...series].reverse().find(p => p.netGoodsRevenue > 0 || p.totalOrders > 0) ??
    series[series.length - 1]

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-slate-500">
        <div className="flex items-center gap-4">
          <span className="inline-flex items-center gap-1.5">
            <span className="h-2.5 w-2.5 rounded-sm bg-blue-600" />
            Doanh thu thuần đơn đã giao (cột)
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="h-2.5 w-2.5 rounded-full bg-amber-500" />
            Tổng đơn phát sinh (đường)
          </span>
        </div>
        {activePoint && (
          <div className="rounded-lg bg-slate-100 px-2.5 py-1 text-slate-700">
            <strong className="font-code">{activePoint.label}</strong>: {activePoint.totalOrders} đơn (
            {activePoint.deliveredOrders} đã giao) · Doanh thu{' '}
            <strong className="font-code text-blue-700">{formatVnd(activePoint.netGoodsRevenue)}</strong> · Lãi gộp{' '}
            <strong className="font-code text-emerald-700">{formatVnd(activePoint.grossProfit)}</strong>
          </div>
        )}
      </div>

      <div className="w-full overflow-x-auto">
        <svg
          role="img"
          aria-label="Biểu đồ doanh thu thuần và số đơn hàng theo ngày"
          viewBox={`0 0 ${width} ${height}`}
          className="h-56 w-full min-w-[460px]"
        >
          {/* Horizontal grid lines + left revenue axis */}
          {revenueTicks.map((tick, index) => (
            <g key={index}>
              <line
                x1={padLeft}
                x2={width - padRight}
                y1={tick.y}
                y2={tick.y}
                stroke="#e2e8f0"
                strokeDasharray={index === 0 ? undefined : '3 3'}
              />
              <text
                x={padLeft - 8}
                y={tick.y + 4}
                textAnchor="end"
                fontSize="10"
                fill="#64748b"
              >
                {formatCompactMillions(tick.value)}
              </text>
            </g>
          ))}

          {/* Right axis max order label */}
          <text x={width - padRight + 6} y={padTop + 4} fontSize="10" fill="#b45309" fontWeight="600">
            {maxOrders} đơn
          </text>
          <text x={width - padRight + 6} y={padTop + plotH + 4} fontSize="10" fill="#64748b">
            0
          </text>

          {/* Revenue bars */}
          {series.map((point, idx) => {
            const cx = padLeft + idx * stepX + stepX / 2
            const barH = (point.netGoodsRevenue / maxRevenue) * plotH
            const y = padTop + plotH - barH
            const isSelected = activePoint?.dateKey === point.dateKey
            const showLabel = idx % labelStride === 0 || idx === series.length - 1
            return (
              <g
                key={point.dateKey}
                className="cursor-pointer"
                onMouseEnter={() => setSelectedDate(point.dateKey)}
                onClick={() => setSelectedDate(point.dateKey)}
              >
                <rect
                  x={cx - barWidth / 2}
                  y={barH > 0 ? y : padTop + plotH - 2}
                  width={barWidth}
                  height={Math.max(2, barH)}
                  rx={4}
                  className="transition-colors duration-150"
                  fill={point.netGoodsRevenue > 0 ? (isSelected ? '#1d4ed8' : '#3b82f6') : '#e2e8f0'}
                >
                  <title>
                    {`${point.dateKey}: ${point.totalOrders} đơn (${point.deliveredOrders} đã giao), doanh thu ${formatVnd(point.netGoodsRevenue)}`}
                  </title>
                </rect>
                {showLabel && (
                  <text
                    x={cx}
                    y={height - 10}
                    textAnchor="middle"
                    fontSize="10"
                    fill={isSelected ? '#0f172a' : '#64748b'}
                    fontWeight={isSelected ? '700' : '400'}
                  >
                    {point.label}
                  </text>
                )}
              </g>
            )
          })}

          {/* Order count line overlay */}
          {series.length > 1 && (
            <polyline
              fill="none"
              stroke="#f59e0b"
              strokeWidth="2.2"
              strokeLinejoin="round"
              strokeLinecap="round"
              points={linePoints}
            />
          )}

          {/* Order count dots */}
          {series.map((point, idx) => {
            const cx = padLeft + idx * stepX + stepX / 2
            const cy = padTop + plotH - (point.totalOrders / maxOrders) * plotH
            return (
              <circle
                key={`dot-${point.dateKey}`}
                cx={cx}
                cy={cy}
                r={activePoint?.dateKey === point.dateKey ? 4.5 : 3.2}
                fill="#ffffff"
                stroke="#d97706"
                strokeWidth="2"
              />
            )
          })}
        </svg>
      </div>
    </div>
  )
}
