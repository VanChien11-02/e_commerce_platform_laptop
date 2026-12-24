import { ShieldAlert } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { isModuleMockEnabled } from '../api/featureFlags'
import { useAuth } from './AuthContext'
import { resolveRouteAccess } from './routeAccess'
import { Button, Card } from '../ui'

export function AccessDeniedPage() {
  const { switchDemoAccount } = useAuth()
  const mockAuth = isModuleMockEnabled('auth')
  return (
    <div className="container-app py-14">
      <Card className="mx-auto max-w-lg p-8 text-center">
        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-rose-50 text-rose-600">
          <ShieldAlert size={28} />
        </div>
        <p className="mt-4 font-code text-xs font-bold uppercase tracking-wider text-rose-600">HTTP 403 · Forbidden</p>
        <h1 className="mt-1 text-2xl font-extrabold text-slate-900">Không có quyền truy cập khu Quản trị</h1>
        <p className="mt-2 text-sm text-slate-600">
          Tài khoản khách hàng không được phép truy cập các trang <code className="font-code">/admin/*</code> và API quản trị.
        </p>
        <div className="mt-6 flex flex-wrap justify-center gap-3">
          <Link to="/">
            <Button variant="primary">Về Cửa hàng</Button>
          </Link>
          {mockAuth && (
            <Button variant="outline" onClick={() => switchDemoAccount(3)}>
              Chuyển sang tài khoản Admin (Demo)
            </Button>
          )}
        </div>
      </Card>
    </div>
  )
}

export function RequireAuth({ children }: { children: ReactNode }) {
  const { role } = useAuth()
  const location = useLocation()
  const decision = resolveRouteAccess(role, 'AUTH')
  if (decision === 'REDIRECT_LOGIN') {
    return <Navigate to={`/login?redirect=${encodeURIComponent(location.pathname + location.search)}`} replace />
  }
  return <>{children}</>
}

export function RequireAdmin({ children }: { children: ReactNode }) {
  const { role } = useAuth()
  const location = useLocation()
  const decision = resolveRouteAccess(role, 'ADMIN')
  if (decision === 'REDIRECT_LOGIN') {
    return <Navigate to={`/login?redirect=${encodeURIComponent(location.pathname + location.search)}`} replace />
  }
  if (decision === 'FORBIDDEN') {
    return <AccessDeniedPage />
  }
  return <>{children}</>
}
