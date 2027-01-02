import { ShieldAlert } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { isModuleMockEnabled } from '../api/featureFlags'
import { Button, Card } from '../ui'
import { useAuth } from './AuthContext'
import { resolveRouteAccess, type RouteRequirement } from './routeAccess'
import { canOpenCart, canOpenCheckout, canOpenOrders } from '../../features/cart/cartAccess'
import { canOpenPayment } from '../../features/payment/paymentModel'

type Props = { children: ReactNode; feature?: 'cart' | 'checkout' | 'order' | 'payment' }

function Guard({ children, requirement, feature }: Props & { requirement: RouteRequirement }) {
  const { role, initializing, switchDemoAccount } = useAuth()
  const location = useLocation()
  const decision = resolveRouteAccess(role, requirement, initializing)
  if (decision === 'WAIT') return <p role="status">Đang kiểm tra phiên đăng nhập…</p>
  if (decision === 'REDIRECT_LOGIN') {
    return <Navigate to={`/login?redirect=${encodeURIComponent(location.pathname + location.search)}`} replace />
  }
  if (decision === 'FORBIDDEN') {
    return (
      <div className="container-app py-14">
        <Card className="mx-auto max-w-lg space-y-4 p-8 text-center">
          <ShieldAlert className="mx-auto text-rose-600" size={28} />
          <p className="font-code text-xs font-bold text-rose-600">HTTP 403 · Forbidden</p>
          <h1 className="text-2xl font-extrabold text-slate-900">
            {requirement === 'ADMIN' ? 'Không có quyền truy cập khu Quản trị' : 'Chỉ khách hàng mới có thể mua hàng'}
          </h1>
          <div className="flex flex-wrap justify-center gap-3">
            <Link to="/"><Button>Về Cửa hàng</Button></Link>
            {isModuleMockEnabled('auth') && requirement === 'ADMIN' && (
              <Button variant="outline" onClick={() => switchDemoAccount(3)}>Chuyển sang tài khoản Admin (Demo)</Button>
            )}
          </div>
        </Card>
      </div>
    )
  }
  if (requirement === 'CUSTOMER' && feature === 'cart' && !canOpenCart()) {
    return <p className="container-app py-12">Chức năng giỏ hàng chưa khả dụng.</p>
  }
  if (requirement === 'CUSTOMER' && feature === 'checkout' && !canOpenCheckout()) {
    return <p className="container-app py-12">Chức năng đặt hàng chưa khả dụng.</p>
  }
  if (requirement === 'CUSTOMER' && feature === 'order' && !canOpenOrders()) {
    return <p className="container-app py-12">Chức năng đơn hàng chưa khả dụng.</p>
  }
  if (requirement === 'CUSTOMER' && feature === 'payment' && !canOpenPayment()) {
    return <p className="container-app py-12">Thanh toán QR hiện chưa khả dụng.</p>
  }
  if (requirement === 'CUSTOMER' && !isModuleMockEnabled('auth') && !feature) {
    return <p className="container-app py-12">Chức năng mua hàng hiện chỉ có ở chế độ demo.</p>
  }
  return <>{children}</>
}

export function RequireAuth(props: Props) {
  return <Guard requirement="AUTH" {...props} />
}

export function RequireCustomer(props: Props) {
  return <Guard requirement="CUSTOMER" {...props} />
}

export function RequireAdmin(props: Props) {
  return <Guard requirement="ADMIN" {...props} />
}
