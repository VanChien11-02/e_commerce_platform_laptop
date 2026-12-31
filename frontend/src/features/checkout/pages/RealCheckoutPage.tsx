import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, ShieldCheck } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { Button, Card, ErrorBanner, MoneyText, SkuTag } from '../../../shared/ui'
import { cartQueryKey, fetchCart } from '../../cart/api'
import type { UserProfile } from '../../user/types'
import { findCheckoutOrder, placeCheckoutOrder, previewCheckout } from '../api'
import { clearAttempt, readAttempt, saveAttempt } from '../checkoutAttempt'
import { expectedQuote, isCheckoutEligible } from '../checkoutModel'
import type { Order } from '../types'

const field = 'mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-100'

export function RealCheckoutPage({ user }: { user: UserProfile }) {
  const navigate = useNavigate()
  const cache = useQueryClient()
  const [selection, setSelection] = useState<number[] | null>(null)
  const [recipientName, setRecipientName] = useState(user.fullName)
  const [recipientPhone, setRecipientPhone] = useState(user.phone ?? '')
  const [shippingAddress, setShippingAddress] = useState(user.address ?? '')
  const [voucherDraft, setVoucherDraft] = useState('')
  const [voucherCode, setVoucherCode] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [ready, setReady] = useState(false)
  const [recovering, setRecovering] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [needsConsent, setNeedsConsent] = useState(false)
  const [recoveryVersion, setRecoveryVersion] = useState(0)
  const attempt = useRef<string | null>(null)
  const sending = useRef(false)

  function finish(order: Order) {
    // Một khi đã biết đơn tồn tại, không cho gửi thêm dù điều hướng/cache bị chậm.
    sending.current = true
    setReady(false)
    try { clearAttempt(user.id) } catch { /* Khôi phục lần sau vẫn trỏ về đúng đơn cũ. */ }
    void cache.invalidateQueries({ queryKey: ['cart'] })
    void cache.invalidateQueries({ queryKey: ['orders'] })
    navigate(`/orders/${order.id}`, { replace: true })
  }

  useEffect(() => {
    let alive = true
    setReady(false); setRecovering(true); setError('')
    async function recover() {
      try {
        const key = readAttempt(user.id)
        attempt.current = key
        const existing = key ? await findCheckoutOrder(key) : null
        if (!alive) return
        if (existing) finish(existing)
        else setReady(true)
      } catch (failure) {
        if (alive) setError('Chưa kiểm tra được kết quả lần đặt hàng trước. ' + normalizeApiError(failure).message)
      } finally { if (alive) setRecovering(false) }
    }
    void recover()
    return () => { alive = false }
    // Component được mount lại theo user.id; không mang trạng thái sang tài khoản khác.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user.id, recoveryVersion])

  const cart = useQuery({ queryKey: cartQueryKey(user.id, 0), queryFn: () => fetchCart(user.id), retry: false })
  const lines = cart.data ?? []
  const eligible = lines.filter(isCheckoutEligible)
  const selectedIds = eligible.filter(line => selection === null || selection.includes(line.id)).map(line => line.id)
  const quote = useQuery({
    queryKey: ['checkout-preview', user.id, selectedIds.join(','), voucherCode, cart.dataUpdatedAt],
    queryFn: () => previewCheckout(selectedIds, voucherCode),
    enabled: ready && selectedIds.length > 0 && selectedIds.length <= 100,
    retry: false,
  })
  const busy = submitting || recovering
  const canSubmit = ready && !busy && !cart.isFetching && !quote.isFetching && !quote.error
    && Boolean(quote.data) && selectedIds.length > 0 && selectedIds.length <= 100 && !needsConsent

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!canSubmit || !quote.data || sending.current) return
    sending.current = true; setSubmitting(true); setError('')
    let success = false
    try {
      const key = attempt.current ?? crypto.randomUUID()
      // Lưu trước POST: F5/mất phản hồi luôn có khóa để tra kết quả. Chỉ lưu UUID.
      saveAttempt(user.id, key); attempt.current = key
      const order = await placeCheckoutOrder({ requestKey: key, cartItemIds: selectedIds, recipientName: recipientName.trim(),
        recipientPhone: recipientPhone.trim(), shippingAddress: shippingAddress.trim(), paymentMethod: 'COD', voucherCode,
        expectedQuote: expectedQuote(quote.data) })
      success = true; finish(order)
    } catch (failure) {
      const apiError = normalizeApiError(failure)
      let message = apiError.message
      if (apiError.fieldErrors) message += ' ' + Object.values(apiError.fieldErrors).join(' ')
      const uncertain = apiError.status === 0 || apiError.status >= 500 || apiError.code === 'CHECKOUT_REQUEST_KEY_REUSED'
      if (uncertain && attempt.current) {
        setRecovering(true)
        try {
          const existing = await findCheckoutOrder(attempt.current)
          if (existing) { success = true; finish(existing); return }
          message += ' Chưa thấy đơn được tạo. Bạn có thể kiểm tra và gửi lại với cùng mã lần đặt hàng.'
        } catch {
          setReady(false)
          message += ' Chưa xác minh được kết quả. Hãy kiểm tra lại kết quả trước khi gửi tiếp.'
        } finally { setRecovering(false) }
      }
      if (apiError.status === 409 && apiError.code !== 'CHECKOUT_REQUEST_KEY_REUSED') {
        setNeedsConsent(true)
        await cache.invalidateQueries({ queryKey: ['cart'] })
        await cache.invalidateQueries({ queryKey: ['checkout-preview', user.id] })
      }
      setError(message)
    } finally { setSubmitting(false); if (!success) sending.current = false }
  }
  function toggle(id: number) {
    const current = selection ?? eligible.map(line => line.id)
    setSelection(current.includes(id) ? current.filter(value => value !== id) : [...current, id])
  }

  return <div className="container-app space-y-6 py-8">
    <Link to="/cart" className="inline-flex items-center gap-2 text-sm font-semibold text-blue-700"><ArrowLeft size={16} /> Về giỏ hàng</Link>
    <div><h1 className="text-2xl font-extrabold text-slate-900">Kiểm tra và đặt hàng</h1>
      <p className="mt-1 text-sm text-slate-600">Chọn sản phẩm cần mua. Giá và voucher được tính lại trước khi tạo đơn.</p></div>
    {recovering && <p role="status">Đang kiểm tra kết quả lần đặt hàng…</p>}
    {error && <ErrorBanner message={error} />}
    {!ready && !recovering && <div className="flex flex-wrap gap-3"><Button onClick={() => setRecoveryVersion(v => v + 1)}>Kiểm tra lại kết quả</Button>
      <Link to="/orders"><Button variant="outline">Xem đơn hàng của tôi</Button></Link></div>}
    <form onSubmit={event => void submit(event)} className="grid items-start gap-6 lg:grid-cols-12">
      <fieldset disabled={busy} className="min-w-0 space-y-5 lg:col-span-7">
        <Card className="space-y-4 p-5">
          <h2 className="text-lg font-bold text-slate-900">1. Chọn sản phẩm</h2>
          {cart.isLoading && <p role="status">Đang tải giỏ hàng…</p>}
          {cart.error && <><ErrorBanner message={normalizeApiError(cart.error).message} /><Button variant="outline" onClick={() => void cart.refetch()}>Tải lại giỏ</Button></>}
          {cart.data && lines.length === 0 && <p className="text-sm text-slate-600">Giỏ hàng đang trống. Về giỏ để chọn laptop.</p>}
          {lines.map(line => {
            // Preview có thể mới hơn GET giỏ (tab khác đổi số lượng/giá). Hiển thị đúng snapshot sẽ gửi trong expectedQuote.
            const shown = (selectedIds.includes(line.id) ? quote.data?.items.find(item => item.cartItemId === line.id) : undefined) ?? line
            return <label key={line.id} className="flex cursor-pointer items-start gap-3 rounded-xl border border-slate-200 p-3">
            <input type="checkbox" className="mt-1 h-4 w-4 shrink-0 accent-blue-600" aria-label={`Mua ${shown.sku}`}
              checked={selectedIds.includes(line.id)} disabled={!isCheckoutEligible(line) || busy} onChange={() => toggle(line.id)} />
            <span className="min-w-0 flex-1 space-y-1 text-sm"><span className="block font-bold text-slate-900">{shown.productName}</span>
              <SkuTag sku={shown.sku} /><span className="block break-words text-xs text-slate-500">{shown.configuration}</span>
              <span className="block text-xs text-slate-600">Số lượng: {shown.quantity} · Bảo hành {shown.warrantyMonths} tháng</span>
              {shown.lineTotal !== null && <MoneyText amount={shown.lineTotal} className="block text-blue-700" />}
              {!isCheckoutEligible(line) && <span className="block text-xs font-semibold text-amber-800">Cần chỉnh giỏ: sản phẩm ngừng bán, thiếu tồn hoặc giá vượt giới hạn.</span>}
            </span>
          </label>})}
          {lines.length > 0 && <p className="text-xs text-slate-500">Đã chọn {selectedIds.length} dòng. Dòng không chọn vẫn nằm trong giỏ sau khi đặt hàng.</p>}
          {selectedIds.length > 100 && <ErrorBanner message="Mỗi đơn tối đa 100 dòng. Vui lòng bỏ chọn bớt sản phẩm." />}
        </Card>
        <Card className="space-y-4 p-5">
          <h2 className="text-lg font-bold text-slate-900">2. Thông tin nhận hàng</h2>
          <label className="block text-sm font-semibold text-slate-700">Tên người nhận<input required maxLength={120} autoComplete="name" className={field}
            value={recipientName} onChange={e => setRecipientName(e.target.value)} /></label>
          <label className="block text-sm font-semibold text-slate-700">Số điện thoại<input required minLength={9} maxLength={20} type="tel" autoComplete="tel" className={field}
            value={recipientPhone} onChange={e => setRecipientPhone(e.target.value)} /></label>
          <label className="block text-sm font-semibold text-slate-700">Địa chỉ giao hàng<textarea required maxLength={1000} autoComplete="street-address" rows={3} className={field}
            value={shippingAddress} onChange={e => setShippingAddress(e.target.value)} /></label>
          <p className="text-xs text-slate-500">Thông tin được lưu riêng trên đơn hàng.</p>
        </Card>
        <Card className="space-y-3 p-5"><h2 className="text-lg font-bold text-slate-900">3. Thanh toán</h2>
          <div className="rounded-xl border border-blue-200 bg-blue-50 p-4"><p className="text-sm font-bold text-blue-950">Thanh toán khi nhận hàng (COD)</p>
            <p className="mt-2 text-xs leading-relaxed text-blue-900">Đơn chờ cửa hàng xác nhận. Đặt COD chưa giữ máy; cửa hàng sẽ kiểm tra tồn kho trước khi xác nhận đơn.</p></div>
        </Card>
      </fieldset>
      <Card className="min-w-0 space-y-4 p-5 lg:col-span-5 lg:sticky lg:top-24">
        <h2 className="text-lg font-bold text-slate-900">Báo giá từ cửa hàng</h2>
        <fieldset disabled={busy} className="space-y-2">
          <label className="block text-sm font-semibold text-slate-700">Mã ưu đãi<input className={field} maxLength={64} value={voucherDraft} onChange={e => setVoucherDraft(e.target.value)} placeholder="Nhập mã voucher" /></label>
          <div className="flex flex-wrap gap-2"><Button variant="outline" disabled={!ready || !selectedIds.length || !voucherDraft.trim()} onClick={() => {
            const code = voucherDraft.trim().toUpperCase(); if (code === voucherCode) void quote.refetch(); else setVoucherCode(code)
          }}>Áp dụng</Button>
            {voucherCode && <Button variant="ghost" onClick={() => { setVoucherCode(null); setVoucherDraft('') }}>Bỏ mã {voucherCode}</Button>}</div>
        </fieldset>
        {!selectedIds.length && <p className="text-sm text-slate-500">Chọn ít nhất một sản phẩm để nhận báo giá.</p>}
        {quote.isFetching && <p role="status" className="text-sm text-slate-600">Đang tính lại giá và ưu đãi…</p>}
        {quote.error && selectedIds.length > 0 && <div className="space-y-2"><ErrorBanner message={normalizeApiError(quote.error).message} />
          <Button variant="outline" disabled={busy} onClick={() => void quote.refetch()}>Kiểm tra báo giá lại</Button></div>}
        {quote.data && selectedIds.length > 0 && <div className="space-y-3 border-t border-slate-200 pt-4 text-sm" aria-live="polite">
          <div className="flex justify-between gap-2"><span>Tạm tính</span><MoneyText amount={quote.data.subtotal} /></div>
          <div className="flex justify-between gap-2"><span>Giảm giá voucher</span><span className="font-semibold text-emerald-700">−{quote.data.discountAmount.toLocaleString('vi-VN')} đ</span></div>
          <div className="flex justify-between gap-2"><span>Phí giao hàng</span><span className="text-emerald-700">Miễn phí</span></div>
          <div className="flex flex-wrap items-baseline justify-between gap-2 border-t border-slate-200 pt-4"><strong>Tổng phải trả</strong><MoneyText amount={quote.data.totalDue} className="text-2xl text-blue-700" /></div>
        </div>}
        {needsConsent && <div className="space-y-3 rounded-xl border border-amber-200 bg-amber-50 p-3 text-sm text-amber-950">
          <p>Thông tin đã thay đổi. Kiểm tra sản phẩm và báo giá mới trước khi đặt lại.</p>
          <Button variant="outline" disabled={busy || quote.isFetching || cart.isFetching || !quote.data || Boolean(quote.error)} onClick={() => { setNeedsConsent(false); setError('') }}>Đồng ý thông tin mới</Button>
        </div>}
        <Button type="submit" size="lg" className="w-full" disabled={!canSubmit}>{submitting ? 'Đang tạo đơn…' : 'Đặt đơn COD'}</Button>
        <p className="flex items-start gap-2 text-xs leading-relaxed text-slate-500"><ShieldCheck size={16} className="shrink-0 text-blue-600" />Mỗi lần đặt có mã chống gửi lặp. Nếu mất kết nối, hãy kiểm tra kết quả trước khi đặt tiếp.</p>
      </Card>
    </form>
  </div>
}
