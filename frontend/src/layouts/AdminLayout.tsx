import { useQuery } from '@tanstack/react-query'
import {
  ArrowLeft,
  Clock,
  Laptop,
  LayoutDashboard,
  Menu,
  MessageSquare,
  PackageCheck,
  QrCode,
  TicketPercent,
  Truck,
  Users,
  Warehouse,
  Wrench,
  X,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { fetchAdminQrOrders } from '../features/payment/api'
import { isModuleMockEnabled } from '../shared/api/featureFlags'
import { useAuth } from '../shared/auth/AuthContext'
import { adminPageEnabled } from '../shared/auth/moduleAccess'
import { mockStore } from '../shared/mock/mockStore'
import { useStoreVersion } from '../shared/mock/useMockStore'
import { formatVnClockLabel, isQrWindowOpen } from '../shared/utils/vnClock'
import { DemoControlBar } from './DemoControlBar'

const ADMIN_NAV = [
  { to: '/admin', label: 'Tổng quan', icon: LayoutDashboard, end: true },
  { to: '/admin/orders', label: 'Xử lý đơn hàng', icon: PackageCheck },
  { to: '/admin/payments', label: 'Đối soát QR', icon: QrCode },
  { to: '/admin/products', label: 'Sản phẩm & SKU', icon: Laptop },
  { to: '/admin/inventory', label: 'Tồn kho SKU', icon: Warehouse },
  { to: '/admin/suppliers', label: 'Nhà cung cấp', icon: Truck },
  { to: '/admin/vouchers', label: 'Voucher', icon: TicketPercent },
  { to: '/admin/reviews', label: 'Đánh giá', icon: MessageSquare },
  { to: '/admin/maintenance', label: 'Vận hành & Tích hợp', icon: Wrench },
  { to: '/admin/users', label: 'Tài khoản', icon: Users },
]

export function AdminLayout() {
  useStoreVersion()
  const { user } = useAuth()
  const { pathname } = useLocation()
  const [drawerOpen, setDrawerOpen] = useState(false)

  useEffect(() => {
    window.scrollTo({ top: 0, left: 0, behavior: 'instant' as ScrollBehavior })
  }, [pathname])

  useEffect(() => {
    if (!drawerOpen) return
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setDrawerOpen(false)
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [drawerOpen])

  const demo = isModuleMockEnabled('auth')
  const visibleNav = ADMIN_NAV.filter(item => adminPageEnabled(item.to))
  const realPaymentsEnabled = !demo && adminPageEnabled('/admin/payments')
  const pendingQrQuery = useQuery({
    queryKey: ['admin', 'payments', 'pending-count'],
    queryFn: () => fetchAdminQrOrders({ status: 'PENDING' }),
    enabled: realPaymentsEnabled,
    retry: false,
    staleTime: 15_000,
  })
  const pendingQrCount = realPaymentsEnabled
    ? (pendingQrQuery.data?.length ?? 0)
    : !demo || !adminPageEnabled('/admin/payments')
      ? 0
      : mockStore.getState().orders.filter(o => o.paymentMethod === 'QR' && o.status === 'PENDING').length
  const qrOpen = isQrWindowOpen()

  const navContent = (
    <div className="flex h-full flex-col justify-between overflow-y-auto">
      <div>
        <div className="flex items-center justify-between border-b border-slate-800 px-5 py-4">
          <Link to={adminPageEnabled('/admin') ? '/admin' : '/admin/users'} onClick={() => setDrawerOpen(false)} className="flex items-center gap-2 font-extrabold text-white">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-blue-600 text-white">
              <Laptop size={17} />
            </span>
            <span className="text-sm">
              LAPTOP<span className="text-sky-400">ADMIN</span>
            </span>
          </Link>
          <span className="font-code rounded bg-blue-500/20 px-1.5 py-0.5 text-[10px] font-bold text-sky-300">
            ADMIN
          </span>
        </div>

        <nav className="space-y-0.5 p-3 text-sm">
          {visibleNav.map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              onClick={() => setDrawerOpen(false)}
              className={({ isActive }) =>
                `flex items-center gap-2.5 rounded-xl px-3 py-2 text-xs font-semibold transition ${
                  isActive
                    ? 'bg-blue-600 text-white shadow-sm'
                    : 'text-slate-300 hover:bg-slate-800/80 hover:text-white'
                }`
              }
            >
              <Icon size={16} />
              <span className="flex-1">{label}</span>
              {to === '/admin/payments' && pendingQrCount > 0 && (
                <span className="font-code rounded-full bg-amber-400 px-1.5 py-0.2 text-[10px] font-bold text-slate-950">
                  {pendingQrCount}
                </span>
              )}
            </NavLink>
          ))}
          {!demo && <>
            <Link to="/profile" className="flex items-center gap-2 rounded-xl px-3 py-2.5 text-xs font-semibold text-slate-300 hover:bg-slate-800">
              <Users size={16} /> Hồ sơ cá nhân
            </Link>
            <Link to="/" className="flex items-center gap-2 rounded-xl px-3 py-2.5 text-xs font-semibold text-slate-300 hover:bg-slate-800">
              <ArrowLeft size={16} /> Xem Cửa hàng
            </Link>
          </>}
        </nav>
      </div>

      {demo && <div className="border-t border-slate-800 p-3.5 text-xs text-slate-300 space-y-2.5">
        <div className="rounded-xl bg-slate-900/90 p-2.5 border border-slate-800">
          <div className="flex items-center gap-1.5 text-sky-300 font-semibold">
            <Clock size={13} /> {formatVnClockLabel()}
          </div>
          <p className="mt-1 text-[11px] text-slate-300">
            {qrOpen ? 'Đang trong khung nhận QR (08:00–20:30)' : 'Ngoài giờ nhận QR (chỉ nhận COD)'}
          </p>
        </div>
        <Link
          to="/"
          className="flex items-center justify-center gap-1.5 rounded-xl border border-slate-700 py-2 font-semibold text-slate-200 transition hover:border-sky-400 hover:text-white"
        >
          <ArrowLeft size={14} /> Xem Cửa hàng
        </Link>
      </div>}
    </div>
  )

  return (
    <div className="flex min-h-screen bg-slate-50 text-slate-900">
      {/* Desktop Sidebar */}
      <aside className="hidden w-64 shrink-0 bg-[#081224] lg:sticky lg:top-0 lg:block lg:h-screen">{navContent}</aside>

      {/* Mobile Drawer */}
      {drawerOpen && (
        <div role="dialog" aria-modal="true" aria-label="Menu quản trị" className="fixed inset-0 z-50 flex lg:hidden">
          <div className="ui-drawer-enter w-64 bg-[#081224] shadow-2xl">{navContent}</div>
          <button
            type="button"
            aria-label="Đóng menu"
            onClick={() => setDrawerOpen(false)}
            className="ui-backdrop-enter flex-1 bg-slate-950/60"
          />
        </div>
      )}

      {/* Main Column */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex items-center justify-between gap-3 border-b border-slate-200 bg-white px-4 py-3 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setDrawerOpen(v => !v)}
              className="rounded-lg border border-slate-200 p-2 text-slate-600 lg:hidden cursor-pointer"
              aria-label="Mở menu quản trị"
            >
              {drawerOpen ? <X size={18} /> : <Menu size={18} />}
            </button>
            <span className="text-sm font-bold text-slate-900">Khu Quản trị Laptop Store</span>
          </div>

          <div className="flex min-w-0 items-center gap-3 text-xs">
            {pendingQrCount > 0 && (
              <Link
                to="/admin/payments"
                className="hidden sm:inline-flex items-center gap-1.5 rounded-full bg-amber-50 border border-amber-200 px-3 py-1 font-semibold text-amber-800 hover:bg-amber-100"
              >
                {pendingQrCount} đơn QR chờ đối chiếu
              </Link>
            )}
            <span className="truncate font-medium text-slate-600" title={user?.fullName}>{user?.fullName}</span>
          </div>
        </header>

        <main className={`flex-1 p-4 sm:p-6 ${demo ? 'pb-20' : ''}`}>
          <Outlet />
        </main>
      </div>

      <DemoControlBar />
    </div>
  )
}
