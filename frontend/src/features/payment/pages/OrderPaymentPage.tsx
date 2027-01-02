import {isModuleMockEnabled} from '../../../shared/api/featureFlags'
import {EmptyState} from '../../../shared/ui'
import {canOpenRealPayment} from '../paymentModel'
import {DemoOrderPaymentPage} from './DemoOrderPaymentPage'
import {RealOrderPaymentPage} from './RealOrderPaymentPage'
export function OrderPaymentPage(){
  if(canOpenRealPayment())return <RealOrderPaymentPage/>
  if(isModuleMockEnabled('auth')&&isModuleMockEnabled('order')&&isModuleMockEnabled('payment'))return <DemoOrderPaymentPage/>
  return <div className="container-app py-10"><EmptyState title="Thanh toán QR hiện chưa khả dụng" description="Vui lòng xem thông tin đơn hàng hoặc liên hệ cửa hàng."/></div>
}
