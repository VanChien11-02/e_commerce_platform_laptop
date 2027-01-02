import { Laptop, LogOut, Mail, Package, Phone, Search, Shield, ShoppingBag, User as UserIcon, X } from 'lucide-react'
import { useQuery } from '@tanstack/react-query'
import { useEffect, useLayoutEffect, useRef, useState, type FormEvent } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { isModuleMockEnabled } from '../shared/api/featureFlags'
import { normalizeApiError } from '../shared/api/httpClient'
import { subscribeNewsletter } from '../shared/api/newsletterApi'
import { useAuth } from '../shared/auth/AuthContext'
import { adminPageEnabled, canOpen } from '../shared/auth/moduleAccess'
import { cartQueryKey, fetchCart } from '../features/cart/api'
import { STORE_BANK_INFO } from '../shared/mock/seedData'
import { useStoreVersion } from '../shared/mock/useMockStore'
import { useToast } from '../shared/ui'
import { isQrWindowOpen } from '../shared/utils/vnClock'
import { DemoControlBar } from './DemoControlBar'
import { AiChatWidget } from '../features/ai-chat/components/AiChatWidget'

export function StoreLayout() {
  const mockVersion = useStoreVersion()
  const { user, logout } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()
  const { pathname, search } = useLocation()
  const isHome = pathname === '/'
  const [searchQuery, setSearchQuery] = useState(() => new URLSearchParams(search).get('q') ?? '')
  const [newsletterEmail, setNewsletterEmail] = useState('')
  const [newsletterBusy, setNewsletterBusy] = useState(false)
  const qrOpen = isQrWindowOpen()
  const headerRef = useRef<HTMLElement>(null)

  // The search and campaign rows wrap differently with viewport size and login state.
  useLayoutEffect(() => {
    const header = headerRef.current!
    const measure = () => {
      const value = `${header.offsetHeight}px`
      header.parentElement?.style.setProperty('--store-header', value)
      document.documentElement.style.setProperty('--store-header', value)
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(header)
    return () => {
      observer.disconnect()
      document.documentElement.style.removeProperty('--store-header')
    }
  }, [])

  useEffect(() => {
    window.scrollTo({ top: 0, left: 0, behavior: 'instant' as ScrollBehavior })
  }, [pathname])

  useEffect(() => {
    if (pathname === '/products') {
      setSearchQuery(new URLSearchParams(search).get('q') ?? '')
    }
  }, [pathname, search])

  const handleNewsletter = async (e: FormEvent) => {
    e.preventDefault()
    if (newsletterBusy) return
    const email = newsletterEmail.trim()
    if (!email || !/^\S+@\S+\.\S+$/.test(email)) {
      toast('Vui lòng nhập địa chỉ email hợp lệ để đăng ký nhận ưu đãi.', 'error')
      return
    }
    setNewsletterBusy(true)
    try {
      const result = await subscribeNewsletter(email)
      setNewsletterEmail('')
      toast(
        result.alreadySubscribed
          ? `Email ${result.email} đã có trong danh sách nhận ưu đãi cuối tuần.`
          : `Đã lưu email ${result.email} nhận thông báo ưu đãi cuối tuần.`,
        'success',
      )
    } catch (err) {
      toast(normalizeApiError(err).message, 'error')
    } finally {
      setNewsletterBusy(false)
    }
  }

  const admin = user?.role === 'ADMIN'
  const catalogMock = isModuleMockEnabled('catalog')
  const showOrders = user?.role === 'CUSTOMER' && canOpen('orders')
  const showCart = !admin && canOpen('cart')
  const showCheckout = !admin && canOpen('checkout')
  const showPayment = showCheckout && canOpen('payment')
  const adminHome = adminPageEnabled('/admin') ? '/admin' : '/admin/users'
  const {data:cart=[]}=useQuery({queryKey:cartQueryKey(user?.id,mockVersion),queryFn:()=>fetchCart(user!.id),enabled:showCart&&user?.role==='CUSTOMER',retry:false})
  const cartCount=showCart&&user?cart.reduce((sum,item)=>sum+item.quantity,0):0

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
      <header ref={headerRef} className="sticky top-0 z-40 border-b border-slate-800/80 bg-[#081224] text-white shadow-md">
        <div className="container-app flex flex-wrap items-center justify-between gap-2 py-3 sm:gap-3 sm:py-3.5">
          <Link to="/" className="flex items-center gap-2 font-extrabold tracking-tight sm:gap-2.5">
            <span className="hidden h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-blue-500 to-blue-700 text-white shadow-sm shadow-blue-500/30 min-[420px]:flex">
              <Laptop size={20} />
            </span>
            <span className="text-base sm:text-lg">
              LAPTOP<span className="text-sky-400">STORE</span>
            </span>
          </Link>

          <form onSubmit={handleSearch} className="order-last w-full md:order-none md:max-w-md md:flex-1">
            <div className="relative flex items-center">
              <Search size={16} className="pointer-events-none absolute left-3.5 text-slate-400" />
              <input
                type="search"
                aria-label="Tìm kiếm laptop theo tên, RAM hoặc mã SKU"
                value={searchQuery}
                onChange={e => setSearchQuery(e.target.value)}
                placeholder={catalogMock ? 'Tìm laptop A15, RAM 32 GB, SKU A32, RTX 4060...' : 'Tìm laptop A15, RAM 32 GB, SKU A15-32, RTX 4060...'}
                className="w-full rounded-full border border-white/15 bg-white/10 py-2 pr-20 pl-10 text-xs text-white placeholder:text-slate-300 transition focus:border-sky-400 focus:bg-white/15 focus:outline-none [&::-webkit-search-cancel-button]:hidden"
              />
              {searchQuery && (
                <button
                  type="button"
                  aria-label="Xóa từ khóa tìm kiếm"
                  onClick={() => {
                    setSearchQuery('')
                    if (pathname === '/products') navigate('/products')
                  }}
                  className="absolute right-12 rounded-full p-1 text-slate-300 transition hover:bg-white/15 hover:text-white cursor-pointer"
                >
                  <X size={13} />
                </button>
              )}
              <button
                type="submit"
                className="absolute right-1.5 rounded-full bg-blue-600 px-3 py-1 text-[11px] font-semibold text-white transition hover:bg-blue-500 cursor-pointer"
              >
                Tìm
              </button>
            </div>
          </form>

          <nav className="flex flex-wrap items-center gap-1 text-xs font-semibold sm:gap-2">
            <NavLink
              to="/products"
              className={({ isActive }) =>
                `inline-flex rounded-lg px-2 py-1.5 transition sm:px-3 sm:py-2 ${
                  isActive ? 'bg-white/15 text-sky-300' : 'text-slate-200 hover:bg-white/10 hover:text-white'
                }`
              }
            >
              Danh mục
            </NavLink>

            {showOrders && (
              <NavLink
                to="/orders"
                title="Đơn hàng"
                className={({ isActive }) =>
                  `inline-flex items-center gap-1.5 rounded-lg p-1.5 transition sm:p-2 lg:px-3 ${
                    isActive ? 'bg-white/15 text-sky-300' : 'text-slate-200 hover:bg-white/10 hover:text-white'
                  }`
                }
              >
                <Package size={15} /> <span className="max-lg:sr-only">Đơn hàng</span>
              </NavLink>
            )}

            {showCart && <Link
              id="store-cart"
              to="/cart"
              className="inline-flex items-center gap-1.5 rounded-full bg-blue-600 px-2 py-1.5 text-white transition hover:bg-blue-500 sm:px-3.5 sm:py-2"
            >
              <ShoppingBag size={15} />
              <span className="max-sm:sr-only">Giỏ hàng</span>
              <span className="font-code rounded-full bg-slate-950/35 px-1.5 py-0.2 text-[11px] text-white">{cartCount}</span>
            </Link>}

            {user ? (
              <div className="flex items-center gap-1.5">
                {admin && (
                  <Link
                    to={adminHome}
                    className="inline-flex items-center gap-1 rounded-full border border-sky-400/40 bg-sky-500/15 px-3 py-2 text-sky-300 hover:bg-sky-500/25"
                  >
                    <Shield size={14} /> Admin
                  </Link>
                )}
                <Link
                  to="/profile"
                  className="inline-flex items-center gap-1.5 rounded-full border border-white/15 bg-white/10 p-2 text-slate-100 hover:bg-white/15 sm:px-3"
                  title="Hồ sơ cá nhân"
                >
                  <UserIcon size={14} />
                  <span className="hidden sm:inline max-w-[110px] truncate">{user.fullName}</span>
                </Link>
                <button
                  type="button"
                  onClick={() => {
                    void logout()
                      .then(() => toast('Đã đăng xuất tài khoản.', 'info'))
                      .catch(() => toast('Đã thoát trên tab này. Máy chủ chưa xác nhận đăng xuất.', 'error'))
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
        {showCheckout && canOpen('voucher') && <div className={`bg-gradient-to-r from-blue-800 via-blue-700 to-blue-700 text-white ${isHome ? 'max-md:hidden' : ''}`}>
          <div className="container-app flex flex-wrap items-center justify-between gap-2 py-1.5 text-xs">
            <div className="flex flex-wrap items-center gap-1.5">
              <span>Ưu đãi laptop cuối tuần · Mã</span>
              <button
                type="button"
                onClick={copyLap300}
                className="font-code rounded bg-slate-950/30 px-1.5 py-0.5 font-bold text-white transition hover:bg-slate-950/45 cursor-pointer"
              >
                LAP300
              </button>
              <span>giảm 300.000 đ cho đơn từ 15 triệu</span>
            </div>
            {showPayment && <span className="hidden text-white/95 md:inline">Chuyển khoản QR: 08:00–20:30 giờ VN · COD nhận cả ngày</span>}
          </div>
        </div>}
      </header>

      <main className="flex-1">
        <Outlet />
      </main>

      <footer className="mt-16 border-t border-slate-800/80 bg-[#060B17] text-slate-300">
        <div className="container-app pt-14 pb-32 sm:pb-36">
          {/* 4-column editorial layout with individual top hairlines */}
          <div className="grid gap-10 sm:grid-cols-2 lg:grid-cols-4">
            {/* Column 1 */}
            <div className="border-t border-slate-700/70 pt-6">
              <h3 className="text-base font-semibold text-sky-300">Sản phẩm</h3>
              <ul className="font-code mt-5 space-y-2.5 text-xs text-slate-400">
                <li><Link to="/products" className="transition hover:text-white">Tất cả laptop</Link></li>
                <li>
                  <Link
                    to={catalogMock ? '/products/laptop-a15?sku=A32' : '/products/dell-a15-gen13?sku=A15-32'}
                    className="transition hover:text-white"
                  >
                    {catalogMock ? 'Laptop A15 · SKU A32' : 'Dell A15 Gen 13 · A15-32'}
                  </Link>
                </li>
                <li>
                  <Link
                    to={catalogMock ? '/products/laptop-b14?sku=B32' : '/products/lenovo-b14-pro?sku=B14-32'}
                    className="transition hover:text-white"
                  >
                    {catalogMock ? 'Ultrabook B14 · SKU B32' : 'Lenovo B14 Pro · B14-32'}
                  </Link>
                </li>
                <li>
                  <Link
                    to={catalogMock ? '/products/studio-c16-rtx?sku=C16G' : '/products/asus-studio-c16?sku=C16-16G'}
                    className="transition hover:text-white"
                  >
                    {catalogMock ? 'Studio C16 · RTX 4060' : 'ASUS Studio C16 · C16-16G'}
                  </Link>
                </li>
                <li><Link to="/products?ram=32" className="transition hover:text-white">Lọc RAM 32 GB</Link></li>
                <li><Link to="/products?ram=32&ssd=1024" className="transition hover:text-white">RAM 32 GB + SSD 1 TB</Link></li>
              </ul>
            </div>

            {/* Column 2 */}
            <div className="border-t border-slate-700/70 pt-6">
              <h3 className="text-base font-semibold text-sky-300">{showCart ? 'Mua sắm & Hỗ trợ' : 'Tài khoản'}</h3>
              <ul className="font-code mt-5 space-y-2.5 text-xs text-slate-400">
                {showCart && <li><Link to="/cart" className="transition hover:text-white">Giỏ hàng theo SKU</Link></li>}
                {showCheckout && <li><Link to="/checkout" className="transition hover:text-white">Đặt hàng{canOpen('voucher') && ' & Mã LAP300'}</Link></li>}
                {showOrders && <li><Link to="/orders" className="transition hover:text-white">Theo dõi đơn &amp; Bảo hành</Link></li>}
                {user
                  ? <li><Link to="/profile" className="transition hover:text-white">Hồ sơ cá nhân</Link></li>
                  : <li><Link to="/login" className="transition hover:text-white">Đăng nhập</Link></li>}
                {showCheckout && <li className="text-slate-400">COD nhận đơn cả ngày</li>}
                {showPayment && <li className="text-slate-400">QR đối chiếu 08:00–20:30 VN</li>}
                {showOrders && <li className="text-slate-400">Bảo hành tính từ ngày giao</li>}
              </ul>
            </div>

            {/* Column 3 */}
            <div className="border-t border-slate-700/70 pt-6">
              <h3 className="text-base font-semibold text-sky-300">{admin ? 'Cửa hàng & Quản trị' : 'Cửa hàng'}</h3>
              <ul className="font-code mt-5 space-y-2.5 text-xs text-slate-400">
                {admin && <>
                  <li><Link to={adminHome} className="transition hover:text-white">{adminHome === '/admin' ? 'Tổng quan quản trị' : 'Quản lý tài khoản'}</Link></li>
                  {adminPageEnabled('/admin/orders') && <li><Link to="/admin/orders" className="transition hover:text-white">Xử lý đơn hàng</Link></li>}
                  {adminPageEnabled('/admin/payments') && <li><Link to="/admin/payments" className="transition hover:text-white">Đối soát QR &amp; Hoàn tiền</Link></li>}
                  {adminPageEnabled('/admin/inventory') && <li><Link to="/admin/inventory" className="transition hover:text-white">Tồn kho SKU</Link></li>}
                </>}
                <li className="text-slate-400">Hotline: {STORE_BANK_INFO.supportPhone}</li>
                <li className="text-slate-400">{STORE_BANK_INFO.storeAddress}</li>
              </ul>
            </div>

            {/* Column 4: Newsletter signup */}
            <div className="border-t border-slate-700/70 pt-6">
              <h3 className="text-base font-semibold leading-snug text-sky-300">
                Đăng ký nhận ưu đãi laptop cuối tuần{isModuleMockEnabled('auth') ? ' (mô phỏng)' : ''}
              </h3>
              <form onSubmit={e => void handleNewsletter(e)} className="mt-5 space-y-3">
                <input
                  type="email"
                  value={newsletterEmail}
                  disabled={newsletterBusy}
                  onChange={e => setNewsletterEmail(e.target.value)}
                  placeholder="Email của bạn"
                  className="font-code w-full rounded-md border border-slate-700/90 bg-slate-950/60 px-3.5 py-2.5 text-xs text-slate-100 placeholder:text-slate-400 transition focus:border-sky-400 focus:outline-none"
                />
                <div className="flex justify-end">
                  <button
                    type="submit"
                    disabled={newsletterBusy}
                    className="rounded-md bg-white px-5 py-2 text-xs font-semibold text-slate-950 transition hover:bg-sky-100 disabled:opacity-60 cursor-pointer"
                  >
                    {newsletterBusy ? 'Đang gửi...' : 'Đăng ký'}
                  </button>
                </div>
              </form>
              <div className="mt-4 flex items-center justify-end gap-3 text-slate-400">
                <a
                  href={`tel:${STORE_BANK_INFO.supportPhone.replace(/\D/g, '')}`}
                  title={STORE_BANK_INFO.supportPhone}
                  className="transition hover:text-sky-300"
                  aria-label="Hotline hỗ trợ"
                >
                  <Phone size={15} />
                </a>
                {showOrders && <Link to="/orders" title="Tra cứu đơn & bảo hành" className="transition hover:text-sky-300" aria-label="Đơn hàng">
                  <Package size={15} />
                </Link>}
                <a
                  href="mailto:support@laptopstore.demo.vn"
                  title="support@laptopstore.demo.vn"
                  className="transition hover:text-sky-300"
                  aria-label="Email hỗ trợ"
                >
                  <Mail size={15} />
                </a>
              </div>
            </div>
          </div>

          {/* Giant Full-Width Outlined Wordmark */}
          <div className="mt-12 mb-8 select-none overflow-hidden" aria-hidden="true">
            <svg viewBox="0 0 1200 175" className="w-full h-auto">
              {/* Geometric Laptop Emblem Outline */}
              <g fill="none" stroke="rgba(148,163,184,0.24)" strokeWidth="1.5">
                <rect x="18" y="34" width="128" height="84" rx="10" />
                <rect x="28" y="44" width="108" height="64" rx="4" />
                <path d="M6 126 L158 126 L146 140 L18 140 Z" />
              </g>
              <text
                x="184"
                y="138"
                fill="none"
                stroke="rgba(148,163,184,0.24)"
                strokeWidth="1.4"
                fontSize="144"
                fontWeight="700"
                letterSpacing="-3"
              >
                LaptopStore
              </text>
            </svg>
          </div>

          {/* Bottom Status & Legal Bar */}
          <div className="font-code flex flex-wrap items-center justify-between gap-4 border-t border-slate-800/70 pt-5 text-[11px] text-slate-400">
            {showPayment && <div className="flex items-center gap-2">
              <span
                className={`h-2 w-2 rounded-full ${qrOpen ? 'bg-sky-400 shadow-[0_0_8px_rgba(56,189,248,0.8)]' : 'bg-amber-400'}`}
              />
              <span>
                {qrOpen
                  ? 'Hệ thống sẵn sàng · QR mở 08:00–20:30 VN · COD 24/7'
                  : 'Ngoài giờ nhận QR · Hệ thống vẫn nhận đơn COD 24/7'}
              </span>
            </div>}
            <div className="flex flex-wrap items-center gap-6">
              {showOrders && <Link to="/orders" className="transition hover:text-white">
                Tra cứu bảo hành
              </Link>}
              <Link to="/products" className="transition hover:text-white">
                Danh mục laptop
              </Link>
            </div>
          </div>
        </div>
      </footer>

      <AiChatWidget />
      <DemoControlBar />
    </div>
  )
}
