import { ShieldCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, Card, EmptyState, ErrorBanner, MoneyText, SkuTag, useToast } from '../../../shared/ui'
import { isQrWindowOpen } from '../../../shared/utils/vnClock'
import { VoucherInput } from '../../voucher/components/VoucherInput'
import type { VoucherPreviewResult } from '../../voucher/types'
import { submitCheckoutOrder } from '../api'
import { PaymentMethodSelector } from '../components/PaymentMethodSelector'
import { PriceChangeAlert } from '../components/PriceChangeAlert'
import type { PaymentMethod } from '../types'

function generateRequestKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `req-${Date.now()}-${Math.random().toString(36).slice(2)}`
}

export function DemoCheckoutPage() {
  useStoreVersion()
  const { user } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()

  const lines = user ? mockStore.getCart(user.id) : []
  const qrOpen = isQrWindowOpen()
  const [recipientName, setRecipientName] = useState(user?.fullName ?? '')
  const [recipientPhone, setRecipientPhone] = useState(user?.phone ?? '')
  const [shippingAddress, setShippingAddress] = useState(user?.address ?? '')
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod | null>(() => (isQrWindowOpen() ? 'QR' : null))
  const [appliedVoucher, setAppliedVoucher] = useState<VoucherPreviewResult | null>(null)
  const [priceSnapshot, setPriceSnapshot] = useState<Record<number, number>>(() => {
    const map: Record<number, number> = {}
    for (const l of lines) map[l.variantId] = l.unitPrice
    return map
  })
  const [requestKey, setRequestKey] = useState<string>(() => generateRequestKey())
  const [priceWarning, setPriceWarning] = useState('')
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    if (!user) return
    const freshLines = mockStore.getCart(user.id)
    const snap: Record<number, number> = {}
    for (const l of freshLines) snap[l.variantId] = l.unitPrice
    setRecipientName(user.fullName)
    setRecipientPhone(user.phone ?? '')
    setShippingAddress(user.address ?? '')
    setAppliedVoucher(null)
    setPriceSnapshot(snap)
    setRequestKey(generateRequestKey())
    setPriceWarning('')
    setError('')
  }, [user?.id])

  if (!user) return null

  if (lines.length === 0) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Chưa có sản phẩm nào để đặt hàng"
          description="Giỏ hàng đang trống. Hãy chọn laptop từ danh mục trước khi đặt hàng."
          action={
            <Link to="/products">
              <Button>Về danh mục laptop</Button>
            </Link>
          }
        />
      </div>
    )
  }

  const subtotal = lines.reduce((sum, l) => sum + l.lineTotal, 0)
  const discountAmount = appliedVoucher?.valid ? appliedVoucher.discountAmount : 0
  const totalDue = subtotal - discountAmount

  const handlePlaceOrder = async () => {
    setError('')
    setPriceWarning('')

    if (!recipientName.trim() || !recipientPhone.trim() || !shippingAddress.trim()) {
      setError('Vui lòng điền đầy đủ họ tên người nhận, số điện thoại và địa chỉ giao hàng.')
      return
    }
    if (!paymentMethod) {
      setError('Vui lòng chọn phương thức thanh toán (COD hoặc chuyển khoản QR trong giờ mở cửa).')
      return
    }

    setSubmitting(true)
    try {
      const order = await submitCheckoutOrder({
        userId: user.id,
        requestKey,
        paymentMethod,
        recipientName,
        recipientPhone,
        shippingAddress,
        voucherCode: appliedVoucher?.valid ? appliedVoucher.voucher?.code : null,
        expectedUnitPrices: priceSnapshot,
      })

      if (order.paymentMethod === 'QR') {
        toast(`Đã tạo đơn QR ${order.orderCode} và giữ máy 30 phút.`, 'success')
        navigate(`/orders/${order.id}/payment`, { replace: true })
      } else {
        toast(`Đã nhận đơn COD ${order.orderCode}. Cửa hàng sẽ kiểm tra và xác nhận còn hàng.`, 'success')
        navigate(`/orders/${order.id}`, { replace: true })
      }
    } catch (err) {
      const normalized = normalizeApiError(err)
      if (normalized.code === 'PRICE_CHANGED') {
        setPriceWarning(normalized.message)
      } else {
        setError(normalized.message)
      }
    } finally {
      setSubmitting(false)
    }
  }

  const acceptCurrentPrices = () => {
    const refreshed: Record<number, number> = {}
    for (const l of lines) refreshed[l.variantId] = l.unitPrice
    setPriceSnapshot(refreshed)
    setPriceWarning('')
    toast('Đã cập nhật theo giá bán mới nhất.', 'info')
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div>
        <h1 className="text-2xl font-extrabold text-slate-900">Xác nhận đặt hàng</h1>
        <p className="mt-1 text-sm text-slate-600">
          Kiểm tra kỹ cấu hình SKU, địa chỉ giao hàng (lưu riêng cho đơn này) và tổng tiền phải trả trước khi gửi.
        </p>
      </div>

      {priceWarning && <PriceChangeAlert message={priceWarning} onAcceptNewPrice={acceptCurrentPrices} />}
      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      <div className="grid gap-6 lg:grid-cols-12">
        <div className="space-y-6 lg:col-span-7">
          <Card className="p-6 space-y-4">
            <h2 className="text-base font-bold text-slate-900">Thông tin nhận hàng</h2>
            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Người nhận *</label>
                <input
                  value={recipientName}
                  onChange={e => setRecipientName(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Số điện thoại *</label>
                <input
                  value={recipientPhone}
                  onChange={e => setRecipientPhone(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
              </div>
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Địa chỉ giao hàng *</label>
              <textarea
                rows={2}
                value={shippingAddress}
                onChange={e => setShippingAddress(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
              <p className="mt-1 text-[11px] text-slate-500">
                Điền sẵn từ hồ sơ cá nhân. Chỉnh sửa tại đây chỉ lưu riêng trên đơn hàng này.
              </p>
            </div>
          </Card>

          <Card className="p-6">
            <PaymentMethodSelector value={paymentMethod} onChange={setPaymentMethod} />
          </Card>
        </div>

        <div className="space-y-4 lg:col-span-5">
          <Card className="p-6 space-y-4">
            <h2 className="text-base font-bold text-slate-900">Chi tiết đơn hàng ({lines.length} cấu hình)</h2>

            <div className="divide-y divide-slate-100">
              {lines.map(l => (
                <div key={l.id} className="flex items-start justify-between gap-3 py-3 text-xs">
                  <div className="space-y-0.5">
                    <div className="flex items-center gap-1.5">
                      <span className="font-bold text-slate-900">{l.product.name}</span>
                      <SkuTag sku={l.variant.sku} />
                    </div>
                    <p className="text-slate-500">{l.configuration}</p>
                    <p className="text-slate-500">
                      SL: <strong>{l.quantity}</strong> · Bảo hành {l.variant.warrantyMonths} tháng
                    </p>
                  </div>
                  <MoneyText amount={l.lineTotal} className="shrink-0 text-slate-900" />
                </div>
              ))}
            </div>

            <VoucherInput userId={user.id} subtotal={subtotal} applied={appliedVoucher} onApply={setAppliedVoucher} />

            <div className="space-y-2 border-t border-slate-200 pt-3 text-sm">
              <div className="flex justify-between text-slate-600">
                <span>Tạm tính</span>
                <MoneyText amount={subtotal} className="text-slate-900" />
              </div>
              <div className="flex justify-between text-slate-600">
                <span>Giảm giá voucher</span>
                <span className="tabular-nums font-bold text-emerald-700">
                  {discountAmount > 0 ? `−${discountAmount.toLocaleString('vi-VN')} đ` : '0 đ'}
                </span>
              </div>
              <div className="flex justify-between text-slate-600">
                <span>Phí giao hàng</span>
                <span className="font-semibold text-emerald-700">Miễn phí</span>
              </div>
              <div className="flex items-baseline justify-between border-t border-slate-200 pt-3">
                <span className="font-bold text-slate-900">Tổng phải trả</span>
                <MoneyText amount={totalDue} className="text-xl text-blue-700" />
              </div>
            </div>

            {paymentMethod === 'QR' && !qrOpen && (
              <p className="rounded-xl border border-amber-200 bg-amber-50 px-3 py-2 text-xs font-semibold text-amber-900">
                Hiện ngoài giờ nhận QR (08:00–20:30). Vui lòng chủ động chọn phương thức <strong>COD</strong> để đặt hàng ngay.
              </p>
            )}

            <Button
              size="lg"
              className="w-full"
              disabled={submitting || !paymentMethod || (paymentMethod === 'QR' && !qrOpen)}
              onClick={() => void handlePlaceOrder()}
            >
              {submitting
                ? 'Đang xử lý đơn hàng...'
                : paymentMethod === 'QR'
                  ? qrOpen
                    ? 'Tạo đơn & Lấy mã QR (giữ máy 30 phút)'
                    : 'QR ngoài giờ — Hãy chọn COD'
                  : 'Đặt đơn COD'}
            </Button>

            <p className="flex items-center justify-center gap-1.5 text-[11px] text-slate-500">
              <ShieldCheck size={14} className="text-blue-600" />
              Mã chống gửi lặp: <code className="font-code">{requestKey.slice(0, 8)}</code>
            </p>
          </Card>
        </div>
      </div>
    </div>
  )
}
