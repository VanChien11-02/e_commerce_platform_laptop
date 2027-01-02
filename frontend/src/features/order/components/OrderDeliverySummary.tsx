import { MoneyText } from '../../../shared/ui'
import type { DeliverySnapshot } from '../../../shared/mock/types'
export const deliveryLabels={PICKUP:'Nhận tại cửa hàng',STANDARD:'Giao tiêu chuẩn',EXPRESS:'Giao nhanh'}
export function OrderDeliverySummary({delivery}:{delivery?:DeliverySnapshot|null}) {
  if(!delivery)return <p className="text-xs text-slate-500">Đơn cũ chưa có thông tin phương thức nhận.</p>
  return <div className="space-y-2 rounded-xl border border-slate-200 bg-slate-50 p-3 text-xs">
    <p className="font-bold text-slate-900">{deliveryLabels[delivery.method]}</p>
    <p>Phí đã chốt: <MoneyText amount={delivery.fee} /></p>
    <p>Dự kiến: {delivery.etaLabel}</p>
    {delivery.distanceMeters!==null && <p>Quãng đường: {(delivery.distanceMeters/1000).toLocaleString('vi-VN')} km</p>}
    {delivery.provider==='FIXTURE' && <p className="font-semibold text-amber-800">Mô phỏng tuyến đường · phí đã lưu theo báo giá lab.</p>}
    {delivery.method==='PICKUP' && <p>Nhận tại {delivery.originAddress}. Với COD, thanh toán tại quầy; đơn đã trả QR không thu thêm. Bảo hành bắt đầu khi hoàn tất bàn giao.</p>}
  </div>
}
