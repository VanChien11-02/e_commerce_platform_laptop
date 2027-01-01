import { Button, MoneyText } from '../../../shared/ui'
import type { DeliveryMethod, DeliveryOptions, DeliverySettings, DeliverySnapshot } from '../types'
const inputClass='mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-100'
export function DeliverySelector({settings,options,address,method,busy,loading,onAddress,onMethod,quotedDelivery}: {
  settings?: DeliverySettings; options?: DeliveryOptions; address: string; method: DeliveryMethod|null; busy: boolean; loading: boolean
  onAddress: (value:string)=>void; onMethod: (value:DeliveryMethod|null)=>void; quotedDelivery?: DeliverySnapshot
}) {
  const choices=options?.options ?? ([
    {method:'PICKUP',label:'Nhận tại cửa hàng',available:Boolean(settings),fee:0,etaLabel:'Sau khi cửa hàng xác nhận sẵn sàng',reason:null},
    {method:'STANDARD',label:'Giao tiêu chuẩn',available:false,fee:null,etaLabel:'1–2 ngày',reason:'Chọn địa chỉ để tính phí.'},
    {method:'EXPRESS',label:'Giao nhanh',available:false,fee:null,etaLabel:'2–4 giờ',reason:'Chọn địa chỉ để tính phí.'},
  ] as const)
  return <div className="space-y-4">
    {settings?.provider==='FIXTURE' && <p className="rounded-lg bg-amber-50 p-3 text-xs font-semibold text-amber-900">Mô phỏng tuyến đường trong lab · chưa gọi Google. Phí sẽ được chốt và lưu vào đơn.</p>}
    {settings?.provider==='NONE' && <p className="text-sm text-amber-800">Chưa cấu hình dịch vụ tuyến đường. Bạn có thể nhận tại cửa hàng.</p>}
    {method==='PICKUP' ? <div className="rounded-xl border border-blue-200 bg-blue-50 p-4 text-sm text-blue-950"><strong>Điểm nhận: {settings?.originAddress}</strong>
      <p className="mt-2 text-xs">Đến nhận sau khi cửa hàng xác nhận. Thanh toán COD tại quầy khi nhận máy.</p>
      <Button variant="ghost" className="mt-2" disabled={busy} onClick={()=>onMethod(null)}>Đổi sang giao tận nơi</Button></div>
      : <div className="space-y-3">
        {Boolean(settings?.destinations.length) && <label className="block text-sm font-semibold text-slate-700">Địa chỉ mẫu (lab)
          <select className={inputClass} disabled={busy} value={settings?.destinations.some(d=>d.address===address)?address:''} onChange={e=>onAddress(e.target.value)}>
            <option value="">Chọn điểm giao mẫu</option>{settings?.destinations.map(d=><option key={d.code} value={d.address}>{d.label}</option>)}
          </select></label>}
        <label className="block text-sm font-semibold text-slate-700">Địa chỉ giao hàng<textarea className={inputClass} maxLength={1000} rows={2} autoComplete="street-address" disabled={busy} value={address} onChange={e=>onAddress(e.target.value)} /></label>
        {loading && <p role="status" className="text-xs text-slate-600">Đang xác định cách giao và phí…</p>}
      </div>}
    <div className="grid gap-3 sm:grid-cols-3" role="group" aria-label="Cách nhận máy">{choices.map(option=>{
      const snapshot=quotedDelivery?.method===option.method?quotedDelivery:undefined
      return <button key={option.method} type="button" disabled={busy||!option.available} aria-label={option.label} aria-pressed={method===option.method}
        onClick={()=>onMethod(option.method)} className={`rounded-xl border p-3 text-left transition disabled:cursor-not-allowed disabled:bg-slate-50 ${method===option.method?'border-blue-600 bg-blue-50 ring-1 ring-blue-600':'border-slate-200 bg-white'}`}>
        <span className="block text-sm font-bold text-slate-900">{option.label}</span>
        <span className="mt-2 block text-sm font-semibold text-blue-700">{(snapshot?.fee??option.fee)===null?'Chưa khả dụng':<MoneyText amount={snapshot?.fee??option.fee??0} />}</span>
        <span className="mt-1 block text-xs text-slate-600">{option.available?(snapshot?.etaLabel??option.etaLabel):option.reason}</span>
      </button>
    })}</div>
  </div>
}
