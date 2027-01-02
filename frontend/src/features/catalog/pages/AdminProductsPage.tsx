import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronDown, ChevronRight, Plus } from 'lucide-react'
import { useRef, useState } from 'react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { PRESET_PRODUCT_IMAGES } from '../../../shared/mock/seedData'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, ErrorBanner, Modal, MoneyText, SkuTag, useToast } from '../../../shared/ui'
import {
  fetchAdminProductDetail,
  fetchAdminProducts,
  fetchCatalogMetadata,
  readMockAdminProductDetailSync,
  readMockAdminProductsSync,
  readMockCatalogMetadataSync,
  saveAdminProduct,
  saveAdminVariant,
  toggleAdminVariantActive,
} from '../api'
import type { AdminProductDetail, AdminProductSummary, AdminVariant, ProductImageDto } from '../types'
import {
  EMPTY_CATALOG_METADATA,
  PRODUCT_IMAGE_FALLBACK,
  SKU_REGEX,
  SLUG_REGEX,
  buildProductImagesForSave,
  catalogQueryKeys,
  formatAdminVariantConfig,
  formatApiError,
  formatWeightGrams,
  getCoverImage,
  handleImageError,
  isSafeImageUrl,
  isStaleRequest,
  parseOptionalPositiveInt,
  parseOptionalWeightKgToGrams,
  parseRequiredInt,
  slugifyProductName,
} from '../viewModel'

function ExpandedProductVariants({
  productId,
  isMock,
  togglingVariantIds,
  onAddVariant,
  onEditVariant,
  onToggleVariant,
}: {
  productId: number
  isMock: boolean
  togglingVariantIds: Set<number>
  onAddVariant: (detail: AdminProductDetail) => void
  onEditVariant: (detail: AdminProductDetail, variant: AdminVariant) => void
  onToggleVariant: (productId: number, variant: AdminVariant) => void
}) {
  useStoreVersion()
  const detailQuery = useQuery({
    queryKey: catalogQueryKeys.adminProduct(productId),
    queryFn: () => fetchAdminProductDetail(productId),
    enabled: !isMock,
  })

  const detail = isMock ? readMockAdminProductDetailSync(productId) : (detailQuery.data ?? null)
  const loading = !isMock && detailQuery.isPending
  const error = !isMock ? detailQuery.error : null

  if (loading) {
    return <p className="border-t border-slate-100 bg-slate-50/70 p-4 text-xs text-slate-500">Đang tải danh sách SKU...</p>
  }
  if (error) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 bg-slate-50/70 p-4">
        <div className="flex-1">
          <ErrorBanner message={formatApiError(error)} />
        </div>
        <Button size="sm" variant="outline" onClick={() => void detailQuery.refetch()}>
          Thử lại
        </Button>
      </div>
    )
  }
  if (!detail) return null

  return (
    <div className="border-t border-slate-100 bg-slate-50/70 p-4 space-y-3">
      <div className="flex justify-end">
        <Button size="sm" onClick={() => onAddVariant(detail)}>
          <Plus size={14} /> Thêm SKU
        </Button>
      </div>
      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
        <table className="w-full text-left text-xs">
          <thead className="border-b border-slate-200 bg-slate-50 text-slate-500">
            <tr>
              <th className="px-3 py-2">SKU</th>
              <th className="px-3 py-2">Cấu hình</th>
              <th className="px-3 py-2 text-right">Giá bán</th>
              <th className="px-3 py-2 text-center">Bảo hành</th>
              <th className="px-3 py-2 text-right">Còn bán</th>
              <th className="px-3 py-2">Trạng thái</th>
              <th className="px-3 py-2 text-right">Thao tác</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {detail.variants.length === 0 ? (
              <tr>
                <td colSpan={7} className="px-3 py-5 text-center text-slate-500">
                  Mẫu này chưa có cấu hình SKU nào.
                </td>
              </tr>
            ) : (
              detail.variants.map(v => {
                const isToggling = togglingVariantIds.has(v.id)
                return (
                  <tr key={v.id}>
                    <td className="px-3 py-2.5"><SkuTag sku={v.sku} /></td>
                    <td className="px-3 py-2.5 text-slate-700">{formatAdminVariantConfig(v)}</td>
                    <td className="px-3 py-2.5 text-right">
                      <MoneyText amount={v.effectivePrice} className="text-blue-700" />
                    </td>
                    <td className="px-3 py-2.5 text-center">{v.warrantyMonths}T</td>
                    <td className="px-3 py-2.5 text-right font-code font-bold">{v.availableQty}</td>
                    <td className="px-3 py-2.5">
                      <Badge tone={v.active ? 'emerald' : 'slate'}>{v.active ? 'Đang bán' : 'Ngừng bán'}</Badge>
                    </td>
                    <td className="px-3 py-2.5 text-right">
                      <div className="flex justify-end gap-1.5">
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={isToggling}
                          onClick={() => onEditVariant(detail, v)}
                        >
                          Sửa
                        </Button>
                        <Button
                          size="sm"
                          variant={v.active ? 'outline' : 'primary'}
                          disabled={isToggling}
                          onClick={() => onToggleVariant(productId, v)}
                        >
                          {isToggling ? 'Đang lưu...' : v.active ? 'Ẩn' : 'Mở bán'}
                        </Button>
                      </div>
                    </td>
                  </tr>
                )
              })
            )}
          </tbody>
        </table>
      </div>
    </div>
  )
}

export function AdminProductsPage() {
  useStoreVersion()
  const isMock = isModuleMockEnabled('catalog')
  const queryClient = useQueryClient()
  const { toast } = useToast()

  const metadataQuery = useQuery({
    queryKey: catalogQueryKeys.metadata,
    queryFn: fetchCatalogMetadata,
    enabled: !isMock,
    staleTime: 60_000,
  })
  const productsQuery = useQuery({
    queryKey: catalogQueryKeys.adminProducts,
    queryFn: fetchAdminProducts,
    enabled: !isMock,
  })

  const metadata = isMock ? readMockCatalogMetadataSync() : (metadataQuery.data ?? EMPTY_CATALOG_METADATA)
  const products = isMock ? readMockAdminProductsSync() : (productsQuery.data ?? [])
  const loading = !isMock && productsQuery.isPending
  const pageError = !isMock ? (metadataQuery.error ?? productsQuery.error) : null

  const [expanded, setExpanded] = useState<Record<number, boolean>>({})
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [loadingProductId, setLoadingProductId] = useState<number | null>(null)
  const [togglingVariantIds, setTogglingVariantIds] = useState<Set<number>>(() => new Set())
  const editRequestIdRef = useRef(0)

  // Product modal state
  const [productModalOpen, setProductModalOpen] = useState(false)
  const [editingProduct, setEditingProduct] = useState<AdminProductDetail | null>(null)
  const [existingImages, setExistingImages] = useState<ProductImageDto[]>([])
  const [pName, setPName] = useState('')
  const [pSlug, setPSlug] = useState('')
  const [pBrandId, setPBrandId] = useState<number>(0)
  const [pCategoryIds, setPCategoryIds] = useState<number[]>([])
  const [pGen, setPGen] = useState('')
  const [pScreen, setPScreen] = useState('')
  const [pWeightText, setPWeightText] = useState('')
  const [pCover, setPCover] = useState('')
  const [pCoverAlt, setPCoverAlt] = useState('')
  const [pDesc, setPDesc] = useState('')
  const [pHighlights, setPHighlights] = useState('')
  const [pLimitations, setPLimitations] = useState('')
  const [pActive, setPActive] = useState(true)

  // Variant modal state
  const [variantModalProduct, setVariantModalProduct] = useState<AdminProductDetail | null>(null)
  const [editingVariant, setEditingVariant] = useState<AdminVariant | null>(null)
  const [vSku, setVSku] = useState('')
  const [vCpuId, setVCpuId] = useState<number>(0)
  const [vGpuId, setVGpuId] = useState<number>(0)
  const [vRam, setVRam] = useState(16)
  const [vSsd, setVSsd] = useState(512)
  const [vColor, setVColor] = useState('Bạc')
  const [vListPriceText, setVListPriceText] = useState('16900000')
  const [vSalePriceText, setVSalePriceText] = useState('')
  const [vWarrantyText, setVWarrantyText] = useState('12')
  const [vActive, setVActive] = useState(true)

  const invalidateCatalogCaches = async (productId?: number) => {
    const jobs = [
      queryClient.invalidateQueries({ queryKey: catalogQueryKeys.catalogRoot }),
      queryClient.invalidateQueries({ queryKey: catalogQueryKeys.adminProductsRoot }),
      queryClient.invalidateQueries({ queryKey: catalogQueryKeys.adminInventoryRoot }),
      queryClient.invalidateQueries({ queryKey: catalogQueryKeys.adminMovementsRoot }),
    ]
    if (productId !== undefined) {
      jobs.push(queryClient.invalidateQueries({ queryKey: catalogQueryKeys.adminProduct(productId) }))
    }
    await Promise.all(jobs)
  }

  const closeProductModal = () => {
    if (submitting) return
    editRequestIdRef.current += 1
    setLoadingProductId(null)
    setProductModalOpen(false)
  }

  const openCreateProduct = () => {
    editRequestIdRef.current += 1
    setLoadingProductId(null)
    setEditingProduct(null)
    setExistingImages([])
    setPName('')
    setPSlug('')
    setPBrandId(metadata.brands[0]?.id ?? 0)
    setPCategoryIds(metadata.categories[0] ? [metadata.categories[0].id] : [])
    setPGen('2026')
    setPScreen('15.6" FHD IPS')
    setPWeightText('1.5')
    setPCover(PRESET_PRODUCT_IMAGES[0].url)
    setPCoverAlt('')
    setPDesc('')
    setPHighlights('')
    setPLimitations('')
    setPActive(true)
    setError('')
    setProductModalOpen(true)
  }

  const openEditProduct = async (summary: AdminProductSummary) => {
    const requestId = ++editRequestIdRef.current
    setLoadingProductId(summary.id)
    setError('')
    try {
      const detail = isMock
        ? readMockAdminProductDetailSync(summary.id)
        : await queryClient.fetchQuery({
            queryKey: catalogQueryKeys.adminProduct(summary.id),
            queryFn: () => fetchAdminProductDetail(summary.id),
            staleTime: 0,
          })
      if (isStaleRequest(editRequestIdRef.current, requestId)) return
      if (!detail) {
        toast('Không tìm thấy chi tiết mẫu laptop.', 'error')
        return
      }
      const cover = getCoverImage(detail.images)
      setEditingProduct(detail)
      setExistingImages(detail.images)
      setPName(detail.name)
      setPSlug(detail.slug)
      setPBrandId(detail.brandId)
      setPCategoryIds([...detail.categoryIds])
      setPGen(detail.generation ?? '')
      setPScreen(detail.screen ?? '')
      // Nạp giá trị chính xác weightGrams / 1000 (KHÔNG dùng formatWeightGrams kẻo làm tròn sai).
      setPWeightText(detail.weightGrams !== null ? String(detail.weightGrams / 1000) : '')
      setPCover(cover?.url ?? '')
      setPCoverAlt(cover?.altText ?? '')
      setPDesc(detail.description)
      setPHighlights(detail.highlights ?? '')
      setPLimitations(detail.limitations ?? '')
      setPActive(detail.active)
      setProductModalOpen(true)
    } catch (err) {
      if (isStaleRequest(editRequestIdRef.current, requestId)) return
      toast(formatApiError(err), 'error')
    } finally {
      if (!isStaleRequest(editRequestIdRef.current, requestId)) {
        setLoadingProductId(null)
      }
    }
  }

  const handleSaveProduct = async () => {
    if (submitting) return
    setError('')

    const trimmedName = pName.trim()
    if (!trimmedName) {
      setError('Tên mẫu laptop không được để trống.')
      return
    }
    if (!pBrandId || pBrandId <= 0) {
      setError('Vui lòng chọn hãng sản xuất.')
      return
    }
    if (pCategoryIds.length === 0) {
      setError('Cần chọn ít nhất một danh mục.')
      return
    }
    const trimmedSlug = pSlug.trim().toLowerCase()
    if (!SLUG_REGEX.test(trimmedSlug)) {
      setError('Slug chỉ gồm chữ thường không dấu, số và dấu gạch ngang (ví dụ: laptop-a15).')
      return
    }
    const parsedWeight = parseOptionalWeightKgToGrams(pWeightText)
    if (!parsedWeight.ok) {
      setError(parsedWeight.error)
      return
    }
    const trimmedCover = pCover.trim()
    if (trimmedCover && !isSafeImageUrl(trimmedCover)) {
      setError('URL ảnh phải bắt đầu bằng "https://" hoặc "/" (không chứa ký tự điều khiển hay dấu "\\").')
      return
    }

    const images = buildProductImagesForSave(
      existingImages,
      trimmedCover,
      pCoverAlt.trim() ? pCoverAlt.trim() : null,
    )

    setSubmitting(true)
    try {
      const saved = await saveAdminProduct({
        id: editingProduct?.id,
        brandId: pBrandId,
        categoryIds: pCategoryIds,
        slug: trimmedSlug,
        name: trimmedName,
        description: pDesc,
        screen: pScreen.trim() ? pScreen.trim() : null,
        weightGrams: parsedWeight.value,
        active: pActive,
        images,
        // Truyền nguyên giá trị ô nhập coverImageUrl cho mockStore để tránh nhân đôi ảnh.
        coverImageUrl: trimmedCover,
        generation: pGen,
        highlights: pHighlights,
        limitations: pLimitations,
      })
      if (!isMock) {
        await invalidateCatalogCaches(saved.id)
      }
      setProductModalOpen(false)
      setExpanded(prev => ({ ...prev, [saved.id]: true }))
      toast(editingProduct ? `Đã cập nhật mẫu ${saved.name}.` : `Đã tạo mẫu ${saved.name}.`, 'success')
    } catch (err) {
      setError(formatApiError(err))
    } finally {
      setSubmitting(false)
    }
  }

  const openCreateVariant = (product: AdminProductDetail) => {
    setVariantModalProduct(product)
    setEditingVariant(null)
    setVSku('')
    setVCpuId(metadata.cpus[0]?.id ?? 0)
    setVGpuId(metadata.gpus[0]?.id ?? 0)
    setVRam(16)
    setVSsd(512)
    setVColor('Bạc')
    setVListPriceText('16900000')
    setVSalePriceText('')
    setVWarrantyText('12')
    setVActive(true)
    setError('')
  }

  const openEditVariant = (product: AdminProductDetail, v: AdminVariant) => {
    setVariantModalProduct(product)
    setEditingVariant(v)
    setVSku(v.sku)
    setVCpuId(v.cpuId)
    setVGpuId(v.gpuId)
    setVRam(v.ramGb)
    setVSsd(v.ssdGb)
    setVColor(v.color)
    setVListPriceText(String(v.listPrice))
    setVSalePriceText(v.salePrice !== null ? String(v.salePrice) : '')
    setVWarrantyText(String(v.warrantyMonths))
    setVActive(v.active)
    setError('')
  }

  const handleSaveVariant = async () => {
    if (!variantModalProduct || submitting) return
    setError('')

    const nextSku = vSku.trim().toUpperCase()
    if (!nextSku || nextSku.length > 64 || !SKU_REGEX.test(nextSku)) {
      setError('Mã SKU tối đa 64 ký tự và chỉ gồm chữ in hoa, số, "_" hoặc "-".')
      return
    }
    if (!vCpuId || !vGpuId) {
      setError('Vui lòng chọn đầy đủ CPU và GPU.')
      return
    }
    const trimmedColor = vColor.trim()
    if (!trimmedColor) {
      setError('Màu sắc không được để trống.')
      return
    }
    const parsedListPrice = parseRequiredInt(vListPriceText, 'Giá niêm yết', {
      min: 1,
      max: Number.MAX_SAFE_INTEGER,
      digitsHint: true,
    })
    if (!parsedListPrice.ok) {
      setError(parsedListPrice.error)
      return
    }
    const parsedSalePrice = parseOptionalPositiveInt(vSalePriceText, 'Giá khuyến mãi', {
      max: Number.MAX_SAFE_INTEGER,
      digitsHint: true,
    })
    if (!parsedSalePrice.ok) {
      setError(parsedSalePrice.error)
      return
    }
    if (parsedSalePrice.value !== null && parsedSalePrice.value >= parsedListPrice.value) {
      setError('Giá khuyến mãi phải nhỏ hơn giá niêm yết.')
      return
    }
    const parsedWarranty = parseRequiredInt(vWarrantyText, 'Số tháng bảo hành', {
      min: 1,
      digitsHint: true,
    })
    if (!parsedWarranty.ok) {
      setError(parsedWarranty.error)
      return
    }

    setSubmitting(true)
    try {
      const saved = await saveAdminVariant(variantModalProduct.id, {
        id: editingVariant?.id,
        sku: nextSku,
        cpuId: vCpuId,
        gpuId: vGpuId,
        ramGb: vRam,
        ssdGb: vSsd,
        color: trimmedColor,
        listPrice: parsedListPrice.value,
        salePrice: parsedSalePrice.value,
        warrantyMonths: parsedWarranty.value,
        active: vActive,
      })
      if (!isMock) {
        await invalidateCatalogCaches(variantModalProduct.id)
      }
      setVariantModalProduct(null)
      toast(
        editingVariant
          ? `Đã cập nhật SKU ${saved.sku}. Các đơn hàng cũ vẫn giữ giá & bảo hành lúc đặt.`
          : `Đã thêm SKU ${saved.sku} (tồn kho ban đầu = 0, hãy nhập lô ở trang Tồn kho).`,
        'success',
      )
    } catch (err) {
      setError(formatApiError(err))
    } finally {
      setSubmitting(false)
    }
  }

  const handleToggleVariant = async (productId: number, v: AdminVariant) => {
    if (togglingVariantIds.has(v.id)) return
    setTogglingVariantIds(prev => new Set(prev).add(v.id))
    try {
      const updated = await toggleAdminVariantActive(v.id, !v.active)
      if (!isMock) {
        // Chờ refetch hoàn tất TRƯỚC khi mở khóa nút Sửa/toggle để tránh ghi đè ngược trạng thái active.
        await invalidateCatalogCaches(productId)
      }
      toast(updated.active ? `Đã mở bán SKU ${updated.sku}.` : `Đã ẩn SKU ${updated.sku}.`, 'success')
    } catch (err) {
      toast(formatApiError(err), 'error')
    } finally {
      setTogglingVariantIds(prev => {
        const next = new Set(prev)
        next.delete(v.id)
        return next
      })
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Quản lý Mẫu laptop &amp; Cấu hình SKU</h1>
          <p className="mt-1 text-xs text-slate-500">
            Mỗi mẫu có nhiều cấu hình có sẵn (SKU duy nhất toàn cửa hàng). Tạo SKU mới có tồn ban đầu bằng 0; số lượng cộng qua phiếu Nhập kho.
          </p>
        </div>
        <Button onClick={openCreateProduct}>
          <Plus size={16} /> Thêm mẫu laptop
        </Button>
      </div>

      {pageError && (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex-1">
            <ErrorBanner message={formatApiError(pageError)} />
          </div>
          <Button
            size="sm"
            variant="outline"
            onClick={() => {
              void metadataQuery.refetch()
              void productsQuery.refetch()
            }}
          >
            Thử lại
          </Button>
        </div>
      )}

      {loading ? (
        <p className="py-10 text-center text-xs text-slate-500">Đang tải danh sách mẫu laptop...</p>
      ) : (
        <div className="space-y-3">
          {products.map(p => {
            const isOpen = Boolean(expanded[p.id])
            return (
              <Card key={p.id} className="overflow-hidden">
                <div className="flex flex-wrap items-center justify-between gap-3 p-4">
                  <button
                    type="button"
                    onClick={() => setExpanded(prev => ({ ...prev, [p.id]: !isOpen }))}
                    className="flex items-center gap-3 text-left cursor-pointer"
                  >
                    {isOpen ? (
                      <ChevronDown size={18} className="text-slate-400" />
                    ) : (
                      <ChevronRight size={18} className="text-slate-400" />
                    )}
                    <img
                      src={p.coverImageUrl || PRODUCT_IMAGE_FALLBACK}
                      alt={p.name}
                      onError={handleImageError}
                      className="h-11 w-16 rounded-lg border border-slate-100 bg-slate-50 object-cover"
                    />
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-bold text-slate-900">{p.name}</span>
                        <Badge tone="blue">{p.brandName}</Badge>
                        <Badge tone="slate">{p.variantCount} SKU</Badge>
                        <Badge tone={p.active ? 'emerald' : 'slate'}>{p.active ? 'Hiển thị' : 'Đang ẩn'}</Badge>
                      </div>
                      <p className="text-xs text-slate-500">
                        {[p.generation, p.screen, formatWeightGrams(p.weightGrams)].filter(Boolean).join(' · ')}
                      </p>
                    </div>
                  </button>

                  <div className="flex items-center gap-2">
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={loadingProductId === p.id}
                      onClick={() => void openEditProduct(p)}
                    >
                      {loadingProductId === p.id ? 'Đang tải...' : 'Sửa mẫu'}
                    </Button>
                  </div>
                </div>

                {isOpen && (
                  <ExpandedProductVariants
                    productId={p.id}
                    isMock={isMock}
                    togglingVariantIds={togglingVariantIds}
                    onAddVariant={openCreateVariant}
                    onEditVariant={openEditVariant}
                    onToggleVariant={(pid, v) => void handleToggleVariant(pid, v)}
                  />
                )}
              </Card>
            )
          })}
        </div>
      )}

      {/* Product Modal */}
      <Modal
        key={editingProduct?.id ?? 'new-product'}
        open={productModalOpen}
        onClose={closeProductModal}
        title={editingProduct ? `Sửa mẫu ${editingProduct.name}` : 'Thêm mẫu laptop mới'}
        maxWidth="max-w-2xl"
      >
        <div className="space-y-3 text-xs">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block font-semibold">Tên mẫu *</label>
              <input
                value={pName}
                disabled={submitting}
                onChange={e => {
                  const next = e.target.value
                  setPName(next)
                  // Chỉ tự sinh slug khi tạo mới; sửa tên mẫu không tự đổi slug để tránh hỏng link cũ.
                  if (!editingProduct) {
                    setPSlug(slugifyProductName(next))
                  }
                }}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Slug URL *</label>
              <input
                value={pSlug}
                disabled={submitting}
                onChange={e => setPSlug(e.target.value)}
                placeholder="laptop-a15"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Hãng *</label>
              <select
                value={pBrandId}
                disabled={submitting}
                onChange={e => setPBrandId(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              >
                <option value={0}>Chọn hãng...</option>
                {metadata.brands.map(b => (
                  <option key={b.id} value={b.id}>{b.name}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">{isMock ? 'Thế hệ / Màn hình' : 'Màn hình'}</label>
              <div className={isMock ? 'grid grid-cols-2 gap-2' : ''}>
                {isMock && (
                  <input
                    value={pGen}
                    disabled={submitting}
                    onChange={e => setPGen(e.target.value)}
                    placeholder="Gen 13"
                    className="rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                  />
                )}
                <input
                  value={pScreen}
                  disabled={submitting}
                  onChange={e => setPScreen(e.target.value)}
                  placeholder='15.6" FHD'
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
            </div>
          </div>

          <div>
            <label className="mb-1 block font-semibold">Danh mục (chọn ít nhất 1) *</label>
            <div className="flex flex-wrap gap-2">
              {metadata.categories.map(c => {
                const checked = pCategoryIds.includes(c.id)
                return (
                  <button
                    key={c.id}
                    type="button"
                    disabled={submitting}
                    onClick={() =>
                      setPCategoryIds(prev => (checked ? prev.filter(x => x !== c.id) : [...prev, c.id]))
                    }
                    className={`rounded-full border px-3 py-1 font-semibold cursor-pointer ${
                      checked ? 'border-blue-600 bg-blue-600 text-white' : 'border-slate-300 bg-white text-slate-700'
                    }`}
                  >
                    {c.name}
                  </button>
                )
              })}
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block font-semibold">Ảnh đại diện (URL https:// hoặc /...)</label>
              <select
                value={PRESET_PRODUCT_IMAGES.some(img => img.url === pCover) ? pCover : ''}
                disabled={submitting}
                onChange={e => {
                  if (e.target.value) setPCover(e.target.value)
                }}
                className="mb-2 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              >
                <option value="">Chọn ảnh mẫu cục bộ...</option>
                {PRESET_PRODUCT_IMAGES.map(img => (
                  <option key={img.url} value={img.url}>{img.label}</option>
                ))}
              </select>
              <input
                value={pCover}
                disabled={submitting}
                onChange={e => setPCover(e.target.value)}
                placeholder="/images/products/laptop-silver.svg"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-xs disabled:bg-slate-100"
              />
              {!isMock && (
                <p className="mt-1 text-[11px] text-slate-500">
                  Bỏ trống sẽ xóa ảnh bìa; ảnh gallery kế tiếp (nếu có) sẽ trở thành ảnh bìa.
                </p>
              )}
            </div>
            <div className="space-y-3">
              <div>
                <label className="mb-1 block font-semibold">Khối lượng (kg, bỏ trống nếu chưa có)</label>
                <input
                  type="text"
                  inputMode="decimal"
                  value={pWeightText}
                  disabled={submitting}
                  onChange={e => setPWeightText(e.target.value)}
                  placeholder="Ví dụ: 1.5 hoặc 1,455"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
              {!isMock && (
                <div>
                  <label className="mb-1 block font-semibold">Mô tả ảnh bìa (alt text)</label>
                  <input
                    value={pCoverAlt}
                    disabled={submitting}
                    onChange={e => setPCoverAlt(e.target.value)}
                    placeholder="Góc trước laptop..."
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                  />
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="mb-1 block font-semibold">Mô tả chung</label>
            <textarea
              rows={2}
              value={pDesc}
              disabled={submitting}
              onChange={e => setPDesc(e.target.value)}
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
            />
          </div>

          {isMock && (
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <label className="mb-1 block font-semibold">Điểm mạnh</label>
                <textarea
                  rows={2}
                  value={pHighlights}
                  disabled={submitting}
                  onChange={e => setPHighlights(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
              <div>
                <label className="mb-1 block font-semibold">Hạn chế</label>
                <textarea
                  rows={2}
                  value={pLimitations}
                  disabled={submitting}
                  onChange={e => setPLimitations(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
            </div>
          )}

          <label className="inline-flex items-center gap-2 font-semibold text-slate-800 cursor-pointer">
            <input
              type="checkbox"
              checked={pActive}
              disabled={submitting}
              onChange={e => setPActive(e.target.checked)}
              className="h-4 w-4 rounded border-slate-300 text-blue-600"
            />
            Đang hiển thị bán
          </label>

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" disabled={submitting} onClick={closeProductModal}>
              Hủy
            </Button>
            <Button disabled={submitting} onClick={() => void handleSaveProduct()}>
              {submitting ? 'Đang lưu...' : 'Lưu mẫu laptop'}
            </Button>
          </div>
        </div>
      </Modal>

      {/* Variant Modal */}
      <Modal
        key={editingVariant?.id ?? `new-variant-${variantModalProduct?.id ?? 'none'}`}
        open={Boolean(variantModalProduct)}
        onClose={() => !submitting && setVariantModalProduct(null)}
        title={
          editingVariant
            ? `Sửa cấu hình SKU ${editingVariant.sku}`
            : `Thêm cấu hình SKU cho ${variantModalProduct?.name}`
        }
      >
        <div className="space-y-3 text-xs">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block font-semibold">Mã SKU (duy nhất) *</label>
              <input
                value={vSku}
                maxLength={64}
                disabled={submitting}
                onChange={e => setVSku(e.target.value.toUpperCase())}
                placeholder="A32T"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Màu sắc *</label>
              <input
                value={vColor}
                disabled={submitting}
                onChange={e => setVColor(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">CPU chuẩn *</label>
              <select
                value={vCpuId}
                disabled={submitting}
                onChange={e => setVCpuId(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              >
                {metadata.cpus.map(c => (
                  <option key={c.id} value={c.id}>{c.model}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">GPU chuẩn *</label>
              <select
                value={vGpuId}
                disabled={submitting}
                onChange={e => setVGpuId(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              >
                {metadata.gpus.map(g => (
                  <option key={g.id} value={g.id}>{g.model}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">RAM (GB)</label>
              <select
                value={vRam}
                disabled={submitting}
                onChange={e => setVRam(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              >
                <option value={8}>8 GB</option>
                <option value={16}>16 GB</option>
                <option value={32}>32 GB</option>
                <option value={64}>64 GB</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">SSD</label>
              <select
                value={vSsd}
                disabled={submitting}
                onChange={e => setVSsd(Number(e.target.value))}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              >
                <option value={256}>256 GB</option>
                <option value={512}>512 GB</option>
                <option value={1024}>1 TB (1024 GB)</option>
                <option value={2048}>2 TB (2048 GB)</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">Giá niêm yết (VND, chỉ chữ số) *</label>
              <input
                type="text"
                inputMode="numeric"
                value={vListPriceText}
                disabled={submitting}
                onChange={e => setVListPriceText(e.target.value)}
                placeholder="16900000"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Giá khuyến mãi (chỉ chữ số, tùy chọn)</label>
              <input
                type="text"
                inputMode="numeric"
                value={vSalePriceText}
                disabled={submitting}
                onChange={e => setVSalePriceText(e.target.value)}
                placeholder="Bỏ trống nếu không giảm"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Bảo hành (tháng) *</label>
              <input
                type="text"
                inputMode="numeric"
                value={vWarrantyText}
                disabled={submitting}
                onChange={e => setVWarrantyText(e.target.value)}
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <div className="flex items-end pb-2">
              <label className="inline-flex items-center gap-2 font-semibold text-slate-800 cursor-pointer">
                <input
                  type="checkbox"
                  checked={vActive}
                  disabled={submitting}
                  onChange={e => setVActive(e.target.checked)}
                  className="h-4 w-4 rounded border-slate-300 text-blue-600"
                />
                Đang mở bán
              </label>
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" disabled={submitting} onClick={() => setVariantModalProduct(null)}>
              Hủy
            </Button>
            <Button disabled={submitting} onClick={() => void handleSaveVariant()}>
              {submitting ? 'Đang lưu...' : 'Lưu cấu hình SKU'}
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
