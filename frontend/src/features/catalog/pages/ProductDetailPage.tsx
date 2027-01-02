import { useQuery, useQueryClient } from '@tanstack/react-query'
import { AlertTriangle, ArrowLeft, CheckCircle2, ShieldCheck, ShoppingBag } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { canOpen } from '../../../shared/auth/moduleAccess'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, DetailSkeleton, EmptyState, ErrorBanner, MoneyText, SkuTag, useToast } from '../../../shared/ui'
import { formatSsd } from '../../../shared/utils/format'
import { isQrWindowOpen } from '../../../shared/utils/vnClock'
import { addCartItem, cartQueryKey, fetchCart } from '../../cart/api'
import { AddToCartButton } from '../../cart/components/AddToCartButton'
import { ProductReviewsSection } from '../../review/components/ProductReviewsSection'
import { fetchCatalogMetadata, fetchProductDetail, readMockCatalogMetadataSync, readMockProductDetailSync } from '../api'
import { VariantSelector } from '../components/VariantSelector'
import {
  EMPTY_CATALOG_METADATA,
  PRODUCT_IMAGE_FALLBACK,
  canCustomerShop,
  catalogQueryKeys,
  formatApiError,
  formatWeightGrams,
  getCoverImage,
  handleImageError,
  resolveSelectedSku,
} from '../viewModel'

export function ProductDetailPage() {
  const storeVersion = useStoreVersion()
  const { slug = '' } = useParams()
  const [searchParams, setSearchParams] = useSearchParams()
  const { user } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const isMock = isModuleMockEnabled('catalog')
  const isCartMock = isModuleMockEnabled('cart')
  const sameCartSource = isMock === isCartMock
  const canShop = canCustomerShop(canOpen('cart') && sameCartSource, user?.role)

  const [error, setError] = useState('')
  const [qty, setQty] = useState(1)
  const [pickedSku, setPickedSku] = useState<string | null>(null)
  const [activeImage, setActiveImage] = useState<string | null>(null)
  const photo = useRef<HTMLImageElement>(null)
  const requestedSkuParam = searchParams.get('sku')?.trim().toUpperCase() || null

  useEffect(() => {
    setError('')
    setQty(1)
    setPickedSku(null)
    setActiveImage(null)
  }, [slug])

  useEffect(() => {
    if (requestedSkuParam && pickedSku && requestedSkuParam !== pickedSku.toUpperCase()) {
      setPickedSku(null)
      setQty(1)
      setError('')
    }
  }, [requestedSkuParam, pickedSku])

  const detailQuery = useQuery({
    queryKey: catalogQueryKeys.detail(slug),
    queryFn: () => fetchProductDetail(slug),
    enabled: !isMock && Boolean(slug),
    // Không dùng keepPreviousData để tránh nháy SKU của sản phẩm cũ khi đổi slug.
  })
  const metadataQuery = useQuery({
    queryKey: catalogQueryKeys.metadata,
    queryFn: fetchCatalogMetadata,
    enabled: !isMock,
    staleTime: 60_000,
  })
  const cartQuery = useQuery({
    queryKey: cartQueryKey(user?.id, storeVersion),
    queryFn: () => fetchCart(user!.id),
    enabled: canShop && !isCartMock && user?.role === 'CUSTOMER',
    retry: false,
  })

  const loading = !isMock && detailQuery.isPending
  const loadError = !isMock ? detailQuery.error : null
  const detail = isMock ? readMockProductDetailSync(slug) : (detailQuery.data ?? null)
  const metadata = isMock ? readMockCatalogMetadataSync() : (metadataQuery.data ?? EMPTY_CATALOG_METADATA)

  if (loading) {
    return <DetailSkeleton label="Đang tải thông tin laptop..." />
  }

  if (loadError) {
    return (
      <div className="container-app space-y-4 py-12">
        <ErrorBanner message={formatApiError(loadError)} />
        <div className="flex gap-2">
          <Button onClick={() => void detailQuery.refetch()}>Thử lại</Button>
          <Link to="/products">
            <Button variant="outline">Về danh sách laptop</Button>
          </Link>
        </div>
      </div>
    )
  }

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

  const { images, variants } = detail
  const categories = metadata.categories.filter(c => detail.categoryIds.includes(c.id))
  const requestedSku = searchParams.get('sku')?.trim().toUpperCase() || null
  const requestedVariantId = searchParams.get('variantId')
  const matchedRequested = requestedSku ? variants.find(v => v.sku.toUpperCase() === requestedSku) : undefined
  const selectedSku = resolveSelectedSku(variants, pickedSku, requestedSku, requestedVariantId)
  const current = selectedSku ? variants.find(v => v.sku === selectedSku) : undefined

  const cover = getCoverImage(images)
  const resolvedImage =
    activeImage && images.some(i => i.url === activeImage)
      ? activeImage
      : (cover?.url ?? PRODUCT_IMAGE_FALLBACK)
  const qrOpen = isQrWindowOpen()
  const inStock = Boolean(current && (current.active ?? true) && current.availableQty > 0)
  const canBuy = canShop && inStock

  const handleSelectSku = (sku: string) => {
    setError('')
    setQty(1)
    setPickedSku(sku)
    setSearchParams({ sku }, { replace: true })
  }

  const handleAddToCart = async () => {
    setError('')
    if (!current || !canBuy) return false
    if (!user) {
      toast('Vui lòng đăng nhập tài khoản khách hàng để thêm vào giỏ.', 'info')
      navigate(`/login?redirect=${encodeURIComponent(`/products/${slug}?sku=${current.sku}`)}`)
      return false
    }
    try {
      await addCartItem(user.id, current.id, qty)
      if (!isCartMock) {
        await queryClient.invalidateQueries({ queryKey: ['cart'] })
      }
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
          <span>{detail.brandName}</span>
          <span>/</span>
          <span className="font-semibold text-slate-900">{detail.name}</span>
        </div>
        {current && <SkuTag sku={`SKU: ${current.sku}`} />}
      </div>

      {requestedSku && !matchedRequested && (
        <ErrorBanner
          message={`Phiên bản "${requestedSku}" không thuộc mẫu ${detail.name}. Hệ thống không tự ghép cấu hình ngoài danh mục — vui lòng chọn phiên bản có sẵn bên dưới.`}
        />
      )}

      {current && current.active === false && (
        <ErrorBanner
          message={`Phiên bản ${current.sku} đã ngừng kinh doanh. Bạn có thể chủ động chọn phiên bản khác đang bán bên dưới.`}
        />
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        <div className="space-y-4 lg:col-span-5">
          <Card className="overflow-hidden p-4 space-y-3">
            <div className="overflow-hidden rounded-xl border border-slate-100 bg-slate-50">
              <img
                ref={photo}
                src={resolvedImage}
                alt={cover?.altText || detail.name}
                onError={handleImageError}
                className="aspect-[16/10] w-full object-cover"
              />
            </div>
            {images.length > 1 && (
              <div className="flex gap-2">
                {images.map((img, idx) => (
                  <button
                    key={img.id ?? img.position}
                    type="button"
                    aria-label={`Xem ảnh ${idx + 1} của ${detail.name}`}
                    aria-pressed={resolvedImage === img.url}
                    onClick={() => setActiveImage(img.url)}
                    className={`overflow-hidden rounded-lg border p-0.5 transition cursor-pointer ${
                      resolvedImage === img.url
                        ? 'border-blue-600 ring-1 ring-blue-600'
                        : 'border-slate-200 hover:border-blue-300'
                    }`}
                  >
                    <img
                      src={img.url}
                      alt={img.altText || ''}
                      onError={handleImageError}
                      className="h-14 w-22 object-cover rounded-md"
                    />
                  </button>
                ))}
              </div>
            )}
          </Card>

          {(detail.description || detail.highlights || detail.limitations) && (
            <Card className="p-5 space-y-3 text-sm">
              <h2 className="font-bold text-slate-900">
                {detail.highlights || detail.limitations ? 'Điểm mạnh & hạn chế thực tế' : 'Mô tả sản phẩm'}
              </h2>
              {detail.description && <p className="text-slate-600 leading-relaxed">{detail.description}</p>}
              {detail.highlights && (
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-3 text-xs text-emerald-950">
                  <strong className="flex items-center gap-1.5 text-emerald-800">
                    <CheckCircle2 size={14} /> Điểm mạnh
                  </strong>
                  <p className="mt-1 leading-relaxed">{detail.highlights}</p>
                </div>
              )}
              {detail.limitations && (
                <div className="rounded-xl border border-amber-200 bg-amber-50/70 p-3 text-xs text-amber-950">
                  <strong className="flex items-center gap-1.5 text-amber-800">
                    <AlertTriangle size={14} /> Hạn chế cần cân nhắc
                  </strong>
                  <p className="mt-1 leading-relaxed">{detail.limitations}</p>
                </div>
              )}
            </Card>
          )}
        </div>

        <div className="space-y-4 lg:col-span-7">
          <Card className="p-6 space-y-5">
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <Badge tone="blue">{detail.brandName}</Badge>
                {categories.map(c => (
                  <Badge key={c.id} tone="slate">
                    {c.name}
                  </Badge>
                ))}
              </div>
              <h1 className="mt-2 text-2xl font-extrabold text-slate-900">
                {detail.name}
                {current ? ` — ${current.ramGb} GB / ${formatSsd(current.ssdGb)}` : ''}
              </h1>

              {current && (
                <div className="mt-3 flex flex-wrap items-baseline gap-3">
                  <MoneyText amount={current.effectivePrice} className="text-3xl text-blue-700" />
                  {current.salePrice !== null && current.salePrice < current.listPrice && (
                    <MoneyText amount={current.listPrice} className="text-sm font-medium text-slate-400 line-through" />
                  )}
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-emerald-700">
                    <ShieldCheck size={15} /> Bảo hành {current.warrantyMonths} tháng từ ngày nhận hàng
                  </span>
                </div>
              )}
            </div>

            {current ? (
              <VariantSelector variants={variants} selectedSku={current.sku} onSelect={handleSelectSku} />
            ) : (
              <p className="rounded-xl border border-slate-200 bg-slate-50 p-4 text-xs text-slate-600">
                Mẫu laptop này hiện chưa có cấu hình SKU đang mở bán.
              </p>
            )}

            {current && (
              <div className="grid grid-cols-2 gap-3 rounded-xl border border-slate-200 bg-slate-50 p-4 text-xs sm:grid-cols-4">
                <div>
                  <span className="block text-[11px] font-medium uppercase tracking-wide text-slate-500">CPU</span>
                  <strong className="text-slate-900">{current.cpuModel}</strong>
                </div>
                <div>
                  <span className="block text-[11px] font-medium uppercase tracking-wide text-slate-500">GPU</span>
                  <strong className="text-slate-900">{current.gpuModel}</strong>
                </div>
                <div>
                  <span className="block text-[11px] font-medium uppercase tracking-wide text-slate-500">Màn hình</span>
                  <strong className="text-slate-900">{detail.screen ?? '—'}</strong>
                </div>
                <div>
                  <span className="block text-[11px] font-medium uppercase tracking-wide text-slate-500">Màu · Nặng</span>
                  <strong className="text-slate-900">
                    {current.color} · {formatWeightGrams(detail.weightGrams)}
                  </strong>
                </div>
              </div>
            )}

            {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

            <div className="flex flex-wrap items-center gap-3">
              {canBuy && current && (
                <div className="inline-flex items-center overflow-hidden rounded-xl border border-slate-300 bg-white">
                  <button
                    type="button"
                    aria-label="Giảm số lượng"
                    disabled={qty <= 1}
                    onClick={() => setQty(q => Math.max(1, q - 1))}
                    className="px-3.5 py-2.5 text-sm font-bold text-slate-700 transition hover:bg-slate-100 active:bg-slate-200 disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
                  >
                    −
                  </button>
                  <span className="font-code w-10 text-center text-sm font-bold">{qty}</span>
                  <button
                    type="button"
                    aria-label="Tăng số lượng"
                    disabled={qty >= current.availableQty}
                    onClick={() => setQty(q => Math.min(current.availableQty, q + 1))}
                    className="px-3.5 py-2.5 text-sm font-bold text-slate-700 transition hover:bg-slate-100 active:bg-slate-200 disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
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
                  cartLines={isCartMock ? undefined : cartQuery.data}
                />
              ) : current && !inStock ? (
                <Button size="lg" className="flex-1 whitespace-normal" disabled>
                  <ShoppingBag size={17} />
                  {current.active === false ? 'Phiên bản ngừng kinh doanh' : 'Phiên bản tạm hết hàng'}
                </Button>
              ) : null}

              {!canShop && (
                <p className="w-full rounded-xl border border-sky-200 bg-sky-50 p-3.5 text-sm text-sky-950">
                  {user?.role === 'ADMIN'
                    ? 'Tài khoản quản trị chỉ xem thông tin sản phẩm.'
                    : !isMock && canOpen('cart')
                      ? 'Để mua bằng API thật, vào giỏ hàng và chọn đúng cấu hình laptop.'
                      : isMock
                        ? 'Đây là dữ liệu mẫu. Bạn chỉ xem được thông tin sản phẩm và chưa thể đặt mua.'
                        : 'Chức năng giỏ hàng chưa được bật cho cấu hình hiện tại.'}
                  {canOpen('cart') && user?.role !== 'ADMIN' && <Link to="/cart" className="ml-2 font-semibold underline">Chọn laptop trong giỏ</Link>}
                </p>
              )}
            </div>

            {canShop && canOpen('checkout') && canOpen('payment') && (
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

          {canOpen('productReviews') && <ProductReviewsSection productId={detail.id} />}
        </div>
      </div>
    </div>
  )
}
