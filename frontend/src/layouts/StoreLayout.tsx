import { Laptop, LogOut, Package, Search, Shield, ShoppingBag, User as UserIcon } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../shared/auth/AuthContext'
import { mockStore } from '../shared/mock/mockStore'
import { STORE_BANK_INFO } from '../shared/mock/seedData'
import { useStoreVersion } from '../shared/mock/useMockStore'
import { useToast } from '../shared/ui'
import { DemoControlBar } from './DemoControlBar'

export function StoreLayout() {
  useStoreVersion()
  const { user, logout } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const [searchQuery, setSearchQuery] = useState('')

  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  const cartCount = user
    ? mockStore.getCart(user.id).reduce((sum, item) => sum + item.quantity, 0)
    : 0

  const handleSearch = (e: FormEvent) => {
    e.preventDefault()
    const q = searchQuery.trim()
    navigate(q ? `/products?q=${encodeURIComponent(q)}` : '/products')
  }

  const copyLap300 = () => {
    void navigator.clipboard?.writeText('LAP300')
    toast('Đã sao chép mã ưu đãi LAP300 (giảm 300.000 đ cho đơn từ 15 triệu).', 'success')
  }

  return (
    <div className="flex min-h-screen flex-col bg-slate-50 text-slate-900">
      <header className="sticky top-0 z-40 border-b border-slate-800/80 bg-[#081224] text-white shadow-md">
        <div className="container-app flex flex-wrap items-center justify-between gap-3 py-3.5">
          <Link to="/" className="flex items-center gap-2.5 font-extrabold tracking-tight">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-blue-500 to-blue-700 text-white shadow-sm shadow-blue-500/30">
              <Laptop size={20} />
            </span>
            <span className="text-lg">
              LAPTOP<span className="text-sky-400">STORE</span>
            </span>
          </Link>

          <form onSubmit={handleSearch} className="order-last w-full md:order-none md:max-w-md md:flex-1">
            <div className="relative flex items-center">
              <Search size={16} className="pointer-events-none absolute left-3.5 text-slate-400" />
              <input
                type="search"
                value={searchQuery}
                onChange={e => setSearchQuery(e.target.value)}
                placeholder="Tìm laptop A15, RAM 32 GB, SKU A32, RTX 4060..."
                className="w-full rounded-full border border-white/15 bg-white/10 py-2 pr-14 pl-10 text-xs text-white placeholder:text-slate-300 focus:border-sky-400 focus:bg-white/15 focus:outline-none"
              />
              <button
                type="submit"
                className="absolute right-1.5 rounded-full bg-blue-600 px-3 py-1 text-[11px] font-semibold text-white hover:bg-blue-500 cursor-pointer"
              >
                Tìm
              </button>
            </div>
          </form>

          <nav className="flex items-center gap-2 text-xs font-semibold">
            <NavLink
              to="/products"
              className={({ isActive }) =>
                `hidden rounded-lg px-3 py-2 transition sm:inline-flex ${
                  isActive ? 'bg-white/15 text-sky-300' : 'text-slate-200 hover:bg-white/10 hover:text-white'
                }`
              }
            >
              Danh mục
            </NavLink>

            {user && (
              <NavLink
                to="/orders"
                className={({ isActive }) =>
                  `hidden items-center gap-1.5 rounded-lg px-3 py-2 transition lg:inline-flex ${
                    isActive ? 'bg-white/15 text-sky-300' : 'text-slate-200 hover:bg-white/10 hover:text-white'
                  }`
                }
              >
                <Package size={15} /> Đơn hàng
              </NavLink>
            )}

            <Link
              to="/cart"
              className="inline-flex items-center gap-1.5 rounded-full bg-blue-600 px-3.5 py-2 text-white hover:bg-blue-500 transition"
            >
              <ShoppingBag size={15} />
              <span>Giỏ hàng</span>
              <span className="font-code rounded-full bg-white/20 px-1.5 py-0.2 text-[11px]">{cartCount}</span>
            </Link>

            {user ? (
              <div className="flex items-center gap-1.5">
                {user.role === 'ADMIN' && (
                  <Link
                    to="/admin"
                    className="inline-flex items-center gap-1 rounded-full border border-sky-400/40 bg-sky-500/15 px-3 py-2 text-sky-300 hover:bg-sky-500/25"
                  >
                    <Shield size={14} /> Admin
                  </Link>
                )}
                <Link
                  to="/profile"
                  className="inline-flex items-center gap-1.5 rounded-full border border-white/15 bg-white/10 px-3 py-2 text-slate-100 hover:bg-white/15"
                  title="Hồ sơ cá nhân"
                >
                  <UserIcon size={14} />
                  <span className="hidden sm:inline max-w-[110px] truncate">{user.fullName}</span>
                </Link>
                <button
                  type="button"
                  onClick={() => {
                    logout()
                    toast('Đã đăng xuất tài khoản.', 'info')
                  }}
                  className="rounded-full border border-white/15 p-2 text-slate-300 hover:bg-white/10 hover:text-white cursor-pointer"
                  title="Đăng xuất"
                  aria-label="Đăng xuất"
                >
                  <LogOut size={14} />
                </button>
              </div>
            ) : (
              <Link
                to="/login"
                className="rounded-full border border-white/20 bg-white/10 px-3.5 py-2 text-white hover:bg-white/20"
              >
                Đăng nhập
              </Link>
            )}
          </nav>
        </div>

        {/* Blue campaign strip */}
        <div className="bg-gradient-to-r from-blue-700 via-blue-600 to-sky-600 text-white">
          <div className="container-app flex flex-wrap items-center justify-between gap-2 py-1.5 text-xs">
            <div className="flex flex-wrap items-center gap-1.5">
              <span>Ưu đãi laptop cuối tuần · Mã</span>
              <button
                type="button"
                onClick={copyLap300}
                className="font-code rounded bg-white/20 px-1.5 py-0.5 font-bold hover:bg-white/30 cursor-pointer"
              >
                LAP300
              </button>
              <span>giảm 300.000 đ cho đơn từ 15 triệu</span>
            </div>
            <span className="text-blue-100">Chuyển khoản QR: 08:00–20:30 giờ VN · COD nhận cả ngày</span>
          </div>
        </div>
      </header>

      <main className="flex-1">
        <Outlet />
      </main>

      <footer className="mt-14 border-t border-slate-200 bg-white">
        <div className="container-app grid gap-6 py-8 text-xs text-slate-600 md:grid-cols-3">
          <div>
            <p className="text-sm font-extrabold text-slate-900">LAPTOP STORE · B2C</p>
            <p className="mt-2 leading-relaxed">
              Cửa hàng bán laptop theo cấu hình nguyên bộ (SKU). Minh bạch giá bán, tồn khả dụng theo từng SKU và thời hạn bảo hành từ ngày giao hàng.
            </p>
          </div>
          <div>
            <p className="font-bold text-slate-900">Chính sách demo</p>
            <ul className="mt-2 space-y-1">
              <li>• COD nhận cả ngày, giữ máy khi cửa hàng xác nhận.</li>
              <li>• QR nhận 08:00–20:30 giờ VN, giữ tạm 30 phút (hạn chuyển 15 phút).</li>
              <li>• Bảo hành tính từ ngày giao thành công theo từng dòng đơn.</li>
            </ul>
          </div>
          <div>
            <p className="font-bold text-slate-900">Liên hệ hỗ trợ &amp; bảo hành (Mô phỏng)</p>
            <p className="mt-2">Hotline: <strong>{STORE_BANK_INFO.supportPhone}</strong></p>
            <p className="mt-1">Địa chỉ: {STORE_BANK_INFO.storeAddress}</p>
            <p className="mt-1 text-slate-500">Khi cần hỗ trợ bảo hành, vui lòng cung cấp mã đơn hàng và mã SKU.</p>
          </div>
        </div>
      </footer>

      <DemoControlBar />
    </div>
  )
}
