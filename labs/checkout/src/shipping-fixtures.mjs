export const routeFixtures=[
  {id:'near',label:'Gần · 2,4km',distanceMeters:2400},
  {id:'medium',label:'Trung bình · 12,2km',distanceMeters:12200},
  {id:'express-edge',label:'Biên giao nhanh · 20km',distanceMeters:20000},
  {id:'standard-edge',label:'Biên tiêu chuẩn · 50km',distanceMeters:50000},
  {id:'far',label:'Ngoài vùng · 80km',distanceMeters:80000},
  {id:'ambiguous',label:'Địa chỉ mơ hồ',distanceMeters:null,error:'AMBIGUOUS_ADDRESS'},
  {id:'no-route',label:'Không có tuyến',distanceMeters:null,error:'NO_ROUTE'},
  {id:'timeout',label:'Google timeout',distanceMeters:null,error:'PROVIDER_TIMEOUT'},
  {id:'quota',label:'Hết quota',distanceMeters:null,error:'QUOTA_EXCEEDED'},
]
export function sampleDeliveryOptions(distanceMeters) {
  if(distanceMeters!==null&&(!Number.isSafeInteger(distanceMeters)||distanceMeters<0))throw new Error('Road distance phải là số nguyên mét không âm hoặc null.')
  const delivery=(id,label,base,included,step,max,eta)=>{
    const available=distanceMeters!==null&&distanceMeters<=max
    return {id,label,available,fee:available?base+Math.max(0,Math.ceil((distanceMeters-included)/1000))*step:null,eta,
      reason:distanceMeters===null?'Chưa có tuyến hợp lệ':distanceMeters>max?'Ngoài vùng phục vụ':null}
  }
  return [{id:'PICKUP',label:'Nhận tại cửa hàng',available:true,fee:0,eta:'Theo giờ cửa hàng',reason:null},
    delivery('STANDARD','Giao tiêu chuẩn',20000,5000,3000,50000,'1–2 ngày'),
    delivery('EXPRESS','Giao nhanh',35000,3000,5000,20000,'2–4 giờ')]
}
