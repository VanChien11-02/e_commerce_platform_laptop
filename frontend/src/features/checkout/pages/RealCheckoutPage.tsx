import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, ShieldCheck } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { Button, Card, ErrorBanner, MoneyText } from '../../../shared/ui'
import { cartQueryKey, fetchCart } from '../../cart/api'
import type { UserProfile } from '../../user/types'
import { fetchDeliverySettings, fetchDeliveryOptions, findCheckoutOrder, placeCheckoutOrder, previewCheckout } from '../api'
import { clearAttempt, readAttempt, saveAttempt } from '../checkoutAttempt'
import { expectedQuote, isCheckoutEligible } from '../checkoutModel'
import type { Order, DeliveryMethod, PaymentMethod } from '../types'
import { deliveryQueryKey, normalizeAddress, millisecondsUntilExpiry, quoteMatchesContext,canResolveDeliveryOptions } from '../deliveryModel'
import { DeliverySelector } from '../components/DeliverySelector'
import { CheckoutItems } from '../components/CheckoutItems'
import { PaymentSelector } from '../components/PaymentSelector'
import { canOpenRealPayment } from '../../payment/paymentModel'

const field = 'mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-100'

export function RealCheckoutPage({ user }: { user: UserProfile }) {
  const navigate = useNavigate()
  const cache = useQueryClient()
  const [selection, setSelection] = useState<number[] | null>(null)
  const [recipientName, setRecipientName] = useState(user.fullName)
  const [recipientPhone, setRecipientPhone] = useState(user.phone ?? '')
  const [shippingAddress, setShippingAddress] = useState(user.address ?? '')
  const [checkedGoogleAddress,setCheckedGoogleAddress]=useState<string|null>(null)
  const [deliveryMethod, setDeliveryMethod] = useState<DeliveryMethod|null>(null)
  const [paymentMethod,setPaymentMethod]=useState<PaymentMethod>('COD')
  const [debouncedAddress,setDebouncedAddress] = useState(normalizeAddress(user.address??''))
  const [tick,setTick] = useState(()=>performance.now())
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
    navigate(`/orders/${order.id}${order.paymentMethod==='QR'&&canOpenRealPayment()?'/payment':''}`, { replace: true })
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

  const homeAddress=normalizeAddress(shippingAddress)
  useEffect(()=>{const timer=setTimeout(()=>setDebouncedAddress(homeAddress),350);return()=>clearTimeout(timer)},[homeAddress])
  useEffect(()=>{const timer=setInterval(()=>setTick(performance.now()),500);return()=>clearInterval(timer)},[])
  const settings=useQuery({queryKey:['delivery-settings',user.id],queryFn:fetchDeliverySettings,retry:false,staleTime:Infinity})
  const addressStable=homeAddress===debouncedAddress
  const optionsAllowed=canResolveDeliveryOptions(settings.data?.provider,deliveryMethod,homeAddress,checkedGoogleAddress,addressStable)
  const deliveryOptions=useQuery({queryKey:['delivery-options',user.id,homeAddress],queryFn:({signal})=>fetchDeliveryOptions(homeAddress,signal),enabled:ready&&Boolean(settings.data)&&optionsAllowed,retry:false,gcTime:0,refetchOnWindowFocus:false})
  const destination=deliveryMethod==='PICKUP'?(settings.data?.originAddress??''):homeAddress
  const optionContextMatches=optionsAllowed&&deliveryOptions.data?.shippingAddress===homeAddress
  const selectedOption=optionContextMatches?deliveryOptions.data?.options.find(option=>option.method===deliveryMethod):undefined
  const deliveryReady=Boolean(settings.data&&deliveryMethod&&(deliveryMethod==='PICKUP'||(addressStable&&selectedOption?.available&&!deliveryOptions.isFetching&&!deliveryOptions.error)))
  const cart = useQuery({ queryKey: cartQueryKey(user.id, 0), queryFn: () => fetchCart(user.id), retry: false, refetchOnWindowFocus:false })
  const lines = cart.data ?? []
  const eligible = lines.filter(isCheckoutEligible)
  const selectedIds = eligible.filter(line => selection === null || selection.includes(line.id)).map(line => line.id)
  const quote = useQuery({
    queryKey: deliveryQueryKey(user.id,selectedIds,voucherCode,destination,deliveryMethod,cart.dataUpdatedAt),
    queryFn: ({signal}) => {
      if(!deliveryReady)throw new Error('Kiểm tra địa chỉ và chọn cách nhận máy trước khi lấy báo giá.')
      return previewCheckout(selectedIds, voucherCode, {deliveryMethod:deliveryMethod!,shippingAddress:destination},signal)
    },
    enabled: ready && selectedIds.length > 0 && selectedIds.length <= 100 && deliveryReady,
    retry: false, gcTime:0, refetchOnWindowFocus:false,
  })
  const currentQuote=quoteMatchesContext(quote.data,selectedIds,destination,deliveryMethod)&&deliveryReady?quote.data:undefined
  const remaining=currentQuote?millisecondsUntilExpiry(currentQuote,tick-currentQuote.requestStartedAt):0
  const expired=Boolean(currentQuote&&remaining<=0)
  const qrEnabled=Boolean(canOpenRealPayment()&&currentQuote?.availablePaymentMethods.includes('QR')&&remaining>0&&!quote.error&&!quote.isFetching)
  useEffect(()=>{if(expired)setNeedsConsent(true)},[expired])
  const busy = submitting || recovering
  const canSubmit = ready && !busy && !cart.isFetching && !quote.isFetching && !quote.error
    && Boolean(currentQuote) && deliveryReady && remaining>0 && selectedIds.length > 0 && selectedIds.length <= 100 && !needsConsent && (paymentMethod==='COD'||qrEnabled)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!canSubmit || !currentQuote || sending.current) return
    if(millisecondsUntilExpiry(currentQuote,performance.now()-currentQuote.requestStartedAt)<=0){setNeedsConsent(true);setError('Báo giá đã hết hạn. Vui lòng lấy báo giá mới.');return}
    sending.current = true; setSubmitting(true); setError('')
    let success = false
    try {
      const key = attempt.current ?? crypto.randomUUID()
      // Lưu trước POST: F5/mất phản hồi luôn có khóa để tra kết quả. Chỉ lưu UUID.
      saveAttempt(user.id, key); attempt.current = key
      const order = await placeCheckoutOrder({ requestKey: key, cartItemIds: selectedIds, recipientName: recipientName.trim(),
        recipientPhone: recipientPhone.trim(), shippingAddress: currentQuote.delivery.destinationAddress, deliveryMethod:currentQuote.delivery.method, quoteId:currentQuote.quoteId, paymentMethod, voucherCode,
        expectedQuote: expectedQuote(currentQuote) })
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
      if ((apiError.status === 409 && apiError.code !== 'CHECKOUT_REQUEST_KEY_REUSED')||apiError.code==='QR_OUTSIDE_HOURS') {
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
          <CheckoutItems lines={lines} selectedIds={selectedIds} busy={busy} quote={currentQuote} onToggle={toggle}/>
          {lines.length > 0 && <p className="text-xs text-slate-500">Đã chọn {selectedIds.length} dòng. Dòng không chọn vẫn nằm trong giỏ sau khi đặt hàng.</p>}
          {selectedIds.length > 100 && <ErrorBanner message="Mỗi đơn tối đa 100 dòng. Vui lòng bỏ chọn bớt sản phẩm." />}
        </Card>
        <Card className="space-y-4 p-5">
          <h2 className="text-lg font-bold text-slate-900">2. Cách nhận máy và phí</h2>
          {settings.error&&<div className="space-y-2"><ErrorBanner message={normalizeApiError(settings.error).message}/><Button variant="outline" onClick={()=>void settings.refetch()}>Tải cách nhận lại</Button></div>}
          {deliveryOptions.error&&deliveryMethod!=='PICKUP'&&<div className="space-y-2"><ErrorBanner message={normalizeApiError(deliveryOptions.error).message}/><Button variant="outline" onClick={()=>void deliveryOptions.refetch()}>Kiểm tra tuyến lại</Button></div>}
          <DeliverySelector settings={settings.data} options={optionContextMatches?deliveryOptions.data:undefined} address={shippingAddress} method={deliveryMethod} busy={busy} loading={deliveryOptions.isFetching||!addressStable}
            onAddress={value=>{setShippingAddress(value);setCheckedGoogleAddress(null)}} onMethod={setDeliveryMethod} quotedDelivery={currentQuote?.delivery}
            onCheckAddress={()=>{if(checkedGoogleAddress===homeAddress)void deliveryOptions.refetch();else setCheckedGoogleAddress(homeAddress)}}/>
        </Card>
        <Card className="space-y-4 p-5">
          <h2 className="text-lg font-bold text-slate-900">3. Thông tin người nhận</h2>
          <label className="block text-sm font-semibold text-slate-700">Tên người nhận<input required maxLength={120} autoComplete="name" className={field}
            value={recipientName} onChange={e => setRecipientName(e.target.value)} /></label>
          <label className="block text-sm font-semibold text-slate-700">Số điện thoại<input required minLength={9} maxLength={20} type="tel" autoComplete="tel" className={field}
            value={recipientPhone} onChange={e => setRecipientPhone(e.target.value)} /></label>
          <p className="text-xs text-slate-500">Thông tin được lưu riêng trên đơn hàng.</p>
        </Card>
        <Card className="space-y-3 p-5"><h2 className="text-lg font-bold text-slate-900">4. Thanh toán</h2>
          <PaymentSelector method={paymentMethod} qrEnabled={qrEnabled} busy={busy} onChange={setPaymentMethod}/>
        </Card>
      </fieldset>
      <Card className="min-w-0 space-y-4 p-5 lg:col-span-5 lg:sticky lg:top-24">
        <h2 className="text-lg font-bold text-slate-900">Báo giá từ cửa hàng</h2>
        <fieldset disabled={busy} className="space-y-2">
          <label className="block text-sm font-semibold text-slate-700">Mã ưu đãi<input className={field} maxLength={64} value={voucherDraft} onChange={e => setVoucherDraft(e.target.value)} placeholder="Nhập mã voucher" /></label>
          <div className="flex flex-wrap gap-2"><Button variant="outline" disabled={!ready || !deliveryReady || quote.isFetching || !selectedIds.length || !voucherDraft.trim()} onClick={() => {
            const code = voucherDraft.trim().toUpperCase(); if (code === voucherCode) void quote.refetch(); else setVoucherCode(code)
          }}>Áp dụng</Button>
            {voucherCode && <Button variant="ghost" onClick={() => { setVoucherCode(null); setVoucherDraft('') }}>Bỏ mã {voucherCode}</Button>}</div>
        </fieldset>
        {!selectedIds.length && <p className="text-sm text-slate-500">Chọn ít nhất một sản phẩm để nhận báo giá.</p>}
        {!deliveryMethod&&<p className="text-sm text-slate-500">Chọn cách nhận máy để xem tổng tiền phải trả.</p>}
        {quote.isFetching && <p role="status" className="text-sm text-slate-600">Đang tính lại giá và ưu đãi…</p>}
        {quote.error && selectedIds.length > 0 && <div className="space-y-2"><ErrorBanner message={normalizeApiError(quote.error).message} />
          <Button variant="outline" disabled={busy||!deliveryReady||quote.isFetching} onClick={() => void quote.refetch()}>Kiểm tra báo giá lại</Button></div>}
        {currentQuote && selectedIds.length > 0 && <div className="space-y-3 border-t border-slate-200 pt-4 text-sm" aria-live="polite">
          <div className="flex justify-between gap-2"><span>Tạm tính</span><MoneyText amount={currentQuote.subtotal} /></div>
          <div className="flex justify-between gap-2"><span>Giảm giá voucher</span><span className="font-semibold text-emerald-700">−{currentQuote.discountAmount.toLocaleString('vi-VN')} đ</span></div>
          <div className="flex justify-between gap-2"><span>{deliveryMethod==='PICKUP'?'Phí nhận tại cửa hàng':'Phí giao hàng'}</span><MoneyText amount={currentQuote.shippingFee}/></div>
          <div className="flex flex-wrap items-baseline justify-between gap-2 border-t border-slate-200 pt-4"><strong>Tổng phải trả</strong><MoneyText amount={currentQuote.totalDue} className="text-2xl text-blue-700" /></div>
          <p role="status" className={`text-xs ${expired?'font-semibold text-amber-900':'text-slate-500'}`}>{expired?'Báo giá đã hết hạn.':`Báo giá còn ${Math.floor(Math.ceil(remaining/1000)/60)}:${String(Math.ceil(remaining/1000)%60).padStart(2,'0')}`}</p>
        </div>}
        {expired&&<Button variant="outline" className="w-full" disabled={busy||quote.isFetching||!deliveryReady} onClick={()=>{setNeedsConsent(true);void quote.refetch()}}>Lấy báo giá mới</Button>}
        {needsConsent && <div className="space-y-3 rounded-xl border border-amber-200 bg-amber-50 p-3 text-sm text-amber-950">
          <p>Thông tin đã thay đổi. Kiểm tra sản phẩm và báo giá mới trước khi đặt lại.</p>
          <Button variant="outline" disabled={busy || quote.isFetching || cart.isFetching || !currentQuote || remaining<=0 || Boolean(quote.error)} onClick={() => { setNeedsConsent(false); setError('') }}>Đồng ý thông tin mới</Button>
        </div>}
        <Button type="submit" size="lg" className="w-full" disabled={!canSubmit}>{submitting ? 'Đang tạo đơn…' : `Đặt đơn ${paymentMethod}`}</Button>
        <p className="flex items-start gap-2 text-xs leading-relaxed text-slate-500"><ShieldCheck size={16} className="shrink-0 text-blue-600" />Mỗi lần đặt có mã chống gửi lặp. Nếu mất kết nối, hãy kiểm tra kết quả trước khi đặt tiếp.</p>
      </Card>
    </form>
  </div>
}
