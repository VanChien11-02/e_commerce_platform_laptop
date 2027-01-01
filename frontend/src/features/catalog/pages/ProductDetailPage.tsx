import { AlertTriangle, ArrowLeft, CheckCircle2, ShieldCheck, ShoppingBag } from 'lucide-react'
import { useRef, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { useAuth } from '../../../shared/auth/AuthContext'
import { canOpen } from '../../../shared/auth/moduleAccess'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, EmptyState, ErrorBanner, MoneyText, SkuTag, useToast } from '../../../shared/ui'
import { formatSsd } from '../../../shared/utils/format'
import { isQrWindowOpen } from '../../../shared/utils/vnClock'
import { AddToCartButton } from '../../cart/components/AddToCartButton'
import { ProductReviewsSection } from '../../review/components/ProductReviewsSection'
import { VariantSelector } from '../components/VariantSelector'

export function ProductDetailPage() {
  useStoreVersion()
  const { slug = '' } = useParams()
  const [searchParams, setSearchParams] = useSearchParams()
  const { user } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [qty, setQty] = useState(1)
  const [activeImage, setActiveImage] = useState<string | null>(null)
  const photo = useRef<HTMLImageElement>(null)

  const detail = mockStore.getProductBySlug(slug)
  if (!detail) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không tìm thấy mẫu laptop"
          description="Sản phẩm có thể đã bị gỡ hoặc đường dẫn không đúng."
          action={
            <Link to="/products">
              <Button>Về danh sách laptop</Button>
            </Link>
          }
        />
      </div>
    )
  }

  const { product, brand, categories, images, variants } = detail
  const requestedSku = searchParams.get('sku')?.toUpperCase()
  const matchedRequested = variants.find(v => v.sku.toUpperCase() === requestedSku)
  const firstAvailable = variants.find(v => v.active && v.inventory.availableQty > 0) ?? variants[0]
  const current = matchedRequested ?? firstAvailable

  const resolvedImage =
    activeImage && images.some(i => i.url === activeImage)
      ? activeImage
      : (images[0]?.url ?? '/images/products/laptop-silver.svg')
  const qrOpen = isQrWindowOpen()
  const demo = isModuleMockEnabled('auth')
  const shopping = demo && user?.role !== 'ADMIN' && canOpen('cart')
  const inStock = current?.active && current.inventory.availableQty > 0
  const canBuy = shopping && inStock

  const handleSelectSku = (sku: string) => {
    setError('')
    setQty(1)
    setSearchParams({ sku }, { replace: true })
  }

  const handleAddToCart = () => {
    setError('')
    if (!current || !canBuy) return false
    if (!user) {
      toast('Vui lòng đăng nhập tài khoản khách hàng để thêm vào giỏ.', 'info')
      navigate(`/login?redirect=${encodeURIComponent(`/products/${slug}?sku=${current.sku}`)}`)
      return false
    }
    try {
      mockStore.addToCart(user.id, current.id, qty)
      return true
    } catch (err) {
      setError(normalizeApiError(err).message)
      return false
    }
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500">
        <div className="flex items-center gap-2">
          <Link to="/products" className="inline-flex items-center gap-1 font-semibold text-blue-600 hover:underline">
            <ArrowLeft size={14} /> Danh mục laptop
          </Link>
          <span>/</span>
          <span>{brand.name}</span>
          <span>/</span>
          <span className="font-semibold text-slate-900">{product.name}</span>
        </div>
        {current && <SkuTag sku={`SKU: ${current.sku}`} />}
      </div>

      {requestedSku && !matchedRequested && (
        <ErrorBanner
          message={`Phiên bản "${requestedSku}" không thuộc mẫu ${product.name}. Hệ thống không tự ghép cấu hình ngoài danh mục — vui lòng chọn phiên bản có sẵn bên dưới.`}
        />
      )}

      {current && !current.active && (
        <ErrorBanner message={`Phiên bản ${current.sku} đã ngừng kinh doanh. Bạn có thể chủ động chọn phiên bản khác đang bán bên dưới.`} />
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Left Gallery & Highlights */}
        <div className="space-y-4 lg:col-span-5">
          <Card className="overflow-hidden p-4 space-y-3">
            <div className="overflow-hidden rounded-xl border border-slate-100 bg-slate-50">
              <img
                ref={photo}
                src={resolvedImage}
                alt={product.name}
                className="aspect-[16/10] w-full object-cover"
              />
            </div>
            {images.length > 1 && (
              <div className="flex gap-2">
                {images.map(img => (
                  <button
                    key={img.id}
                    type="button"
                    onClick={() => setActiveImage(img.url)}
                    className={`overflow-hidden rounded-lg border p-0.5 cursor-pointer ${
                      resolvedImage === img.url ? 'border-blue-600 ring-1 ring-blue-600' : 'border-slate-200'
                    }`}
                  >
                    <img src={img.url} alt="" className="h-14 w-22 object-cover rounded-md" />
                  </button>
                ))}
              </div>
            )}
          </Card>

          <Card className="p-5 space-y-3 text-sm">
            <h2 className="font-bold text-slate-900">Điểm mạnh &amp; hạn chế thực tế</h2>
            <p className="text-slate-600 leading-relaxed">{product.description}</p>
            <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-3 text-xs text-emerald-950">
              <strong className="flex items-center gap-1.5 text-emerald-800">
                <CheckCircle2 size={14} /> Điểm mạnh
              </strong>
              <p className="mt-1 leading-relaxed">{product.highlights}</p>
            </div>
            <div className="rounded-xl border border-amber-200 bg-amber-50/70 p-3 text-xs text-amber-950">
              <strong className="flex items-center gap-1.5 text-amber-800">
                <AlertTriangle size={14} /> Hạn chế cần cân nhắc
              </strong>
              <p className="mt-1 leading-relaxed">{product.limitations}</p>
            </div>
          </Card>
        </div>

        {/* Right SKU Selector & Purchase Panel */}
        <div className="space-y-4 lg:col-span-7">
          <Card className="p-6 space-y-5">
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <Badge tone="blue">{brand.name}</Badge>
                {categories.map(c => (
                  <Badge key={c.id} tone="slate">
                    {c.name}
                  </Badge>
                ))}
              </div>
              <h1 className="mt-2 text-2xl font-extrabold text-slate-900">
                {product.name}
                {current ? ` — ${current.ramGb} GB / ${formatSsd(current.ssdGb)}` : ''}
              </h1>

              {current && (
                <div className="mt-3 flex flex-wrap items-baseline gap-3">
                  <MoneyText amount={current.price} className="text-3xl text-blue-700" />
                  {current.salePrice !== null && current.salePrice < current.listPrice && (
                    <MoneyText amount={current.listPrice} className="text-sm font-medium text-slate-400 line-through" />
                  )}
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-emerald-700">
                    <ShieldCheck size={15} /> Bảo hành {current.warrantyMonths} tháng từ ngày nhận hàng
                  </span>
                </div>
              )}
            </div>

            {current && (
              <VariantSelector variants={variants} selectedSku={current.sku} onSelect={handleSelectSku} />
            )}

            {current && (
              <div className="grid grid-cols-2 gap-3 rounded-xl border border-slate-200 bg-slate-50 p-4 text-xs sm:grid-cols-4">
                <div>
                  <span className="block text-[10px] uppercase text-slate-400">CPU</span>
                  <strong className="text-slate-900">{current.cpuModel}</strong>
                </div>
                <div>
                  <span className="block text-[10px] uppercase text-slate-400">GPU</span>
                  <strong className="text-slate-900">{current.gpuModel}</strong>
                </div>
                <div>
                  <span className="block text-[10px] uppercase text-slate-400">Màn hình</span>
                  <strong className="text-slate-900">{product.screen}</strong>
                </div>
                <div>
                  <span className="block text-[10px] uppercase text-slate-400">Màu · Nặng</span>
                  <strong className="text-slate-900">
                    {current.color} · {product.weightKg} kg
                  </strong>
                </div>
              </div>
            )}

            {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

            <div className="flex flex-wrap items-center gap-3">
              {canBuy && current && (
                <div className="inline-flex items-center rounded-xl border border-slate-300 bg-white">
                  <button
                    type="button"
                    onClick={() => setQty(q => Math.max(1, q - 1))}
                    className="px-3 py-2.5 text-sm font-bold text-slate-700 hover:bg-slate-50 cursor-pointer"
                  >
                    −
                  </button>
                  <span className="font-code w-10 text-center text-sm font-bold">{qty}</span>
                  <button
                    type="button"
                    onClick={() => setQty(q => Math.min(current.inventory.availableQty, q + 1))}
                    className="px-3 py-2.5 text-sm font-bold text-slate-700 hover:bg-slate-50 cursor-pointer"
                  >
                    +
                  </button>
                </div>
              )}

              {canBuy && current ? (
                <AddToCartButton
                  key={`${user?.id}-${current.id}`}
                  userId={user?.id}
                  sku={current.sku}
                  photo={photo}
                  onAdd={handleAddToCart}
                />
              ) : !inStock && (
                <Button size="lg" className="flex-1 whitespace-normal" disabled>
                  <ShoppingBag size={17} />
                  {current && !current.active ? 'Phiên bản ngừng kinh doanh' : 'Phiên bản tạm hết hàng'}
                </Button>
              )}
              {!shopping && (
                <p className="w-full rounded-xl border border-sky-200 bg-sky-50 p-3.5 text-sm text-sky-950">
                  {demo
                    ? 'Tài khoản quản trị chỉ xem thông tin sản phẩm.'
                    : 'Đây là dữ liệu mẫu. Bạn chỉ xem được thông tin sản phẩm và chưa thể đặt mua.'}
                </p>
              )}
            </div>

            {shopping && canOpen('checkout') && canOpen('payment') && (
              <div
                className={`rounded-xl border p-3.5 text-xs leading-relaxed ${
                  qrOpen
                    ? 'border-blue-200 bg-blue-50/70 text-blue-950'
                    : 'border-amber-200 bg-amber-50/80 text-amber-950'
                }`}
              >
                <strong>Quy tắc giữ hàng &amp; thanh toán:</strong> Giỏ hàng chưa giữ máy. Đơn <strong>COD</strong> nhận cả
                ngày và chỉ giữ máy khi cửa hàng xác nhận. Đơn <strong>QR</strong> nhận từ 08:00 đến trước 20:30 giờ VN
                (giữ máy ngay 30 phút, hạn chuyển 15 phút).{' '}
                {!qrOpen && <span className="font-bold">Hiện ngoài khung giờ QR — bạn vẫn có thể đặt COD.</span>}
              </div>
            )}
          </Card>

          {canOpen('productReviews') && <ProductReviewsSection productId={product.id} />}
        </div>
      </div>
    </div>
  )
}
