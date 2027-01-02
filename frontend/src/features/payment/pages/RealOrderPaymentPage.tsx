import {useQuery,useQueryClient} from '@tanstack/react-query'
import {useEffect,useRef,useState} from 'react'
import {Link,useParams} from 'react-router-dom'
import {useAuth} from '../../../shared/auth/AuthContext'
import {normalizeApiError} from '../../../shared/api/httpClient'
import {Button,Card,EmptyState,ErrorBanner,Modal,MoneyText,OrderStatusPill,PaymentStatusPill} from '../../../shared/ui'
import {formatDateTimeVN} from '../../../shared/utils/format'
import {cancelOrderAction} from '../../order/api'
import {fetchOrderPaymentDetail,reportOrderTransfer} from '../api'
import {paymentQueryKey,paymentState} from '../paymentModel'
import {DemoQrGraphic} from '../components/QrPaymentPanel'
import {VietQrCodeCard} from '../components/VietQrCodeCard'
import type {OrderStatus,PaymentStatus} from '../../../shared/mock/types'
const countdown=(ms:number)=>`${Math.floor(ms/60000)}:${String(Math.floor(ms/1000)%60).padStart(2,'0')}`

export function RealOrderPaymentPage(){
  const {id}=useParams(),{user}=useAuth(),cache=useQueryClient(),orderId=Number(id)
  const valid=Number.isSafeInteger(orderId)&&orderId>0
  const [tick,setTick]=useState(()=>performance.now()),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState(''),[cancelOpen,setCancelOpen]=useState(false)
  const sending=useRef(false)
  useEffect(()=>{const timer=setInterval(()=>setTick(performance.now()),500);return()=>clearInterval(timer)},[])
  const query=useQuery({queryKey:paymentQueryKey(user?.id??0,orderId),queryFn:()=>fetchOrderPaymentDetail(orderId),enabled:Boolean(user)&&valid,retry:false,refetchInterval:5000})
  const detail=query.data,elapsed=detail?Math.max(0,tick-detail.requestStartedAt):0
  const observedDeadlines=useRef(new Set<string>())
  useEffect(()=>{observedDeadlines.current.clear()},[user?.id,orderId])
  useEffect(()=>{
    if(!detail||detail.paymentMethod!=='QR'||detail.status!=='PENDING'||query.isFetching)return
    const crossed=['payBy','holdUntil'].filter(field=>{
      const target=detail[field as 'payBy'|'holdUntil'],key=`${field}:${target}`
      const budget=Date.parse(target??'')-Date.parse(detail.serverNow)
      if(!Number.isFinite(budget)||observedDeadlines.current.has(key))return false
      // A fresh server read already observed a past deadline; do not fetch it again.
      if(budget<=0){observedDeadlines.current.add(key);return false}
      return elapsed>=budget
    })
    if(crossed.length===0)return
    for(const field of crossed)observedDeadlines.current.add(`${field}:${detail[field as 'payBy'|'holdUntil']}`)
    void query.refetch()
  },[detail,elapsed,query.isFetching,query.refetch])
  const fresh=Boolean(detail&&!query.error&&!query.isFetching&&elapsed<10000)
  const view=detail?paymentState(detail,elapsed,fresh):undefined
  async function act(action:'report'|'cancel'){
    if(!user||!detail||!view||sending.current||!(action==='report'?view.canReport:view.canCancel))return
    sending.current=true;setBusy(true);setError('');setNotice('')
    try{
      if(action==='report'){
        await reportOrderTransfer(orderId)
        setNotice('Đã báo chuyển khoản. Cửa hàng sẽ đối chiếu; hạn giữ máy không thay đổi. Nếu đã chuyển, vui lòng không chuyển lại.')
      }else{await cancelOrderAction(orderId,user.id,'Khách hủy vì chưa chuyển khoản');setCancelOpen(false);setNotice('Đã hủy đơn và nhả phần máy giữ tạm.')}
      await cache.invalidateQueries({queryKey:['orders']});await query.refetch()
    }catch(failure){setError(normalizeApiError(failure).message);await query.refetch()}
    finally{sending.current=false;setBusy(false)}
  }
  if(!user)return null
  if(!valid)return <div className="container-app py-10"><EmptyState title="Mã đơn hàng không hợp lệ" action={<Link to="/orders"><Button>Về đơn hàng</Button></Link>}/></div>
  if(!detail)return <div className="container-app space-y-4 py-10">{query.isPending?<p role="status">Đang tải thông tin thanh toán…</p>:<><ErrorBanner message={normalizeApiError(query.error).message}/><Button onClick={()=>void query.refetch()}>Tải thanh toán lại</Button></>}<Link to="/orders" className="block text-sm text-blue-700">Về đơn hàng của tôi</Link></div>
  return <div className="container-app space-y-5 py-8">
    <Link to={`/orders/${orderId}`} className="text-sm font-semibold text-blue-700">← Chi tiết đơn {detail.orderCode}</Link>
    <div className="flex flex-wrap items-center gap-3"><h1 className="text-2xl font-extrabold text-slate-900">Thanh toán QR · {detail.orderCode}</h1><OrderStatusPill status={detail.status as OrderStatus}/><PaymentStatusPill status={detail.paymentStatus as PaymentStatus}/></div>
    {query.error&&<ErrorBanner message={'Chưa cập nhật được trạng thái. Tạm khóa thao tác thanh toán. '+normalizeApiError(query.error).message}/>}
    {error&&<ErrorBanner message={error}/>}{notice&&<p role="status" className="rounded-xl bg-blue-50 p-4 text-sm text-blue-950">{notice}</p>}
    <section aria-labelledby="payment-money-title"><Card className="space-y-3 p-5">
      <h2 id="payment-money-title" className="font-bold">Đối chiếu và hoàn tiền</h2>
      <dl className="grid gap-3 text-sm sm:grid-cols-3">
        <div><dt>Đã đối chiếu</dt><dd><MoneyText amount={detail.money.received}/></dd></div>
        <div><dt>Đang chờ hoàn</dt><dd><MoneyText amount={detail.money.refundPending}/></dd></div>
        <div><dt>Đã hoàn</dt><dd><MoneyText amount={detail.money.refunded}/></dd></div>
      </dl>
      {detail.matchedTransactions.map(tx=><div key={tx.id} className="space-y-1 border-t border-slate-100 pt-2 text-xs">
        <p className="break-all">Giao dịch: {tx.bankReference}</p><MoneyText amount={tx.amount}/>
        {tx.content&&<p className="break-words">Nội dung: {tx.content}</p>}
        <p>Ghi có: {formatDateTimeVN(tx.creditedAt)}</p>
        {tx.refundAmount>0&&<p>Khoản hoàn: <MoneyText amount={tx.refundAmount}/> · {tx.refundStatus}</p>}
        {tx.refundReference&&<p className="break-all">Mã hoàn: {tx.refundReference}</p>}
        {tx.refundedAt&&<p>Ngày hoàn: {formatDateTimeVN(tx.refundedAt)}</p>}
        {tx.note&&<p className="break-words">{tx.note}</p>}
      </div>)}
      <p className="text-xs text-slate-500">Khoản thu và hoàn do cửa hàng đối chiếu; báo đã chuyển không xác nhận tiền.</p>
    </Card></section>
    <div className="grid gap-6 lg:grid-cols-12"><div className="space-y-4 lg:col-span-8">
      {detail.paymentMethod!=='QR'?<Card className="p-5">Đơn COD không có yêu cầu chuyển khoản QR.</Card>:<>
        <Card className="space-y-3 p-5">
          <h2 className="text-lg font-bold">{view?.state==='paid'?'Đã xác nhận thanh toán QR':view?.state==='ended'?'Đơn đã kết thúc hoặc hết hạn giữ hàng':view?.state==='review'?'Giao dịch cần đối chiếu thêm':view?.state==='waitingVerification'?'Đang chờ cửa hàng đối chiếu':'Chờ chuyển khoản'}</h2>
          {view?.state==='paid'?<p className="text-sm text-emerald-900">Cửa hàng đã xác nhận thanh toán. Khi nhận máy bạn không cần trả thêm.</p>:view?.state==='ended'?<p className="text-sm">Không chuyển thêm. Nếu đã chuyển tiền, liên hệ {detail.bankInfo.supportPhone} kèm mã đơn và mã giao dịch để cửa hàng kiểm tra.</p>:view?.state==='review'?<p className="text-sm">Khoản tiền cần kiểm tra thêm. Không chuyển lại toàn bộ đơn; liên hệ {detail.bankInfo.supportPhone} kèm mã đơn.</p>:view?.state==='waitingVerification'?<p className="text-sm">Nếu bạn đã chuyển, vui lòng không chuyển lại. Báo đã chuyển và tải lại trang không gia hạn giữ máy.</p>:<p className="text-sm">Đơn đã giữ đủ máy. Thông tin chuyển khoản chỉ hiển thị khi còn hạn và trạng thái đã được cập nhật.</p>}
          {detail.status==='PENDING'&&<div className="space-y-1 text-xs text-slate-600"><p>Hạn chuyển: {detail.payBy?formatDateTimeVN(detail.payBy):'—'} · còn {countdown(view?.payRemaining??0)}</p><p>Hạn giữ máy: {detail.holdUntil?formatDateTimeVN(detail.holdUntil):'—'} · còn {countdown(view?.holdRemaining??0)}</p></div>}
          {!fresh&&detail.status==='PENDING'&&<p role="status" className="text-xs text-amber-900">Đang kiểm tra trạng thái mới nhất; chưa mời thanh toán.</p>}
          <Button variant="outline" disabled={query.isFetching||busy} onClick={()=>void query.refetch()}>Cập nhật trạng thái</Button>
        </Card>
        {view?.showQr&&<Card className="space-y-4 p-5">
          {detail.bankInfo.vietqrImageUrl
            ? <p className="rounded-lg border border-blue-200 bg-blue-50 p-3 text-sm font-semibold text-blue-950">VietQR chuẩn NAPAS 247 — quét mã bằng ứng dụng ngân hàng để tự động điền đúng số tiền và nội dung chuyển khoản.</p>
            : <p className="rounded-lg bg-amber-50 p-3 text-sm font-semibold text-amber-950">Mô phỏng đồ án — QR minh họa, không dùng chuyển tiền thật.</p>}
          <div className="flex flex-wrap items-center gap-6">
            <VietQrCodeCard
              bankInfo={detail.bankInfo}
              fallbackSeed={detail.transferCode??detail.orderCode}
              orderCode={detail.orderCode}
              onCopyPayload={payload=>{void navigator.clipboard?.writeText(payload);setNotice('Đã sao chép chuỗi chuẩn VietQR (EMVCo).')}}
              fallbackGraphic={<DemoQrGraphic seed={detail.transferCode??detail.orderCode}/>}
            />
            <dl className="min-w-0 flex-1 space-y-2 text-sm"><div><dt className="text-slate-500">Ngân hàng</dt><dd className="font-semibold text-slate-900">{detail.bankInfo.bankName}{detail.bankInfo.vietqrBankBin?` · BIN ${detail.bankInfo.vietqrBankBin}`:''}</dd></div><div><dt className="text-slate-500">Tài khoản</dt><dd className="flex flex-wrap items-center gap-2"><span className="break-all font-bold">{detail.bankInfo.accountNumber}</span><button type="button" className="text-xs font-semibold text-blue-700 underline cursor-pointer" onClick={()=>{void navigator.clipboard?.writeText(detail.bankInfo.accountNumber);setNotice(`Đã sao chép số tài khoản: ${detail.bankInfo.accountNumber}`)}}>Sao chép</button></dd></div><div><dt className="text-slate-500">Người nhận</dt><dd className="font-semibold text-slate-900">{detail.bankInfo.accountHolder}</dd></div><div><dt className="text-slate-500">Số tiền</dt><dd className="flex flex-wrap items-center gap-2"><MoneyText amount={detail.totalDue} className="text-base text-blue-700"/><button type="button" className="text-xs font-semibold text-blue-700 underline cursor-pointer" onClick={()=>{void navigator.clipboard?.writeText(String(detail.totalDue));setNotice(`Đã sao chép số tiền: ${detail.totalDue}`)}}>Sao chép</button></dd></div><div><dt className="text-slate-500">Nội dung</dt><dd className="flex flex-wrap items-center gap-2"><span className="break-all font-bold text-blue-800">{detail.transferCode}</span>{detail.transferCode&&<button type="button" className="text-xs font-semibold text-blue-700 underline cursor-pointer" onClick={()=>{void navigator.clipboard?.writeText(detail.transferCode!);setNotice(`Đã sao chép nội dung chuyển khoản: ${detail.transferCode}`)}}>Sao chép</button>}</dd></div></dl>
          </div>
          <div className="flex flex-wrap gap-3"><Button disabled={busy||!view.canReport} onClick={()=>void act('report')}>{busy?'Đang xử lý…':'Tôi đã chuyển khoản'}</Button><Button variant="outline" disabled={busy||!view.canCancel} onClick={()=>setCancelOpen(true)}>Hủy vì chưa chuyển</Button></div>
          <p className="text-xs text-slate-600">Bấm báo chuyển chỉ gửi thông báo, không xác nhận đã thanh toán. Quản trị viên đối chiếu thủ công.</p>
        </Card>}
      </>}
    </div><Card className="h-fit space-y-4 p-5 lg:col-span-4"><h2 className="font-bold">Tóm tắt đơn {detail.orderCode}</h2>{detail.items.map(item=><div key={item.id} className="space-y-1 border-b border-slate-100 pb-3 text-xs"><p>{item.productName} · {item.sku} × {item.quantity}</p><MoneyText amount={item.lineTotal}/></div>)}<div className="flex flex-wrap justify-between gap-2"><strong>Tổng đơn</strong><MoneyText amount={detail.totalDue}/></div><p className="text-xs text-slate-500">Số tiền gồm phí giao hàng và ưu đãi đã chốt khi đặt.</p></Card></div>
    <Modal open={cancelOpen} onClose={()=>{if(!busy)setCancelOpen(false)}} title="Hủy vì chưa chuyển khoản"><div className="space-y-4 text-sm"><p>Chỉ xác nhận nếu bạn chưa chuyển tiền. Thao tác sẽ hủy đơn và nhả máy đang giữ.</p><Button variant="danger" disabled={busy||!view?.canCancel} onClick={()=>void act('cancel')}>Xác nhận chưa chuyển và hủy đơn</Button></div></Modal>
  </div>
}
