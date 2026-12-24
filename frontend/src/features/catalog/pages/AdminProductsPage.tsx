import { ChevronDown, ChevronRight, Plus } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { mockStore } from '../../../shared/mock/mockStore'
import { PRESET_PRODUCT_IMAGES } from '../../../shared/mock/seedData'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, ErrorBanner, Modal, MoneyText, SkuTag, useToast } from '../../../shared/ui'
import { effectiveVariantPrice, formatSsd } from '../../../shared/utils/format'
import { saveAdminProduct, saveAdminVariant, toggleAdminVariantActive } from '../api'
import type { Product, ProductVariant } from '../types'

export function AdminProductsPage() {
  useStoreVersion()
  const { toast } = useToast()
  const state = mockStore.getState()

  const [expanded, setExpanded] = useState<Record<number, boolean>>({ 1: true })
  const [error, setError] = useState('')

  // Product modal state
  const [productModalOpen, setProductModalOpen] = useState(false)
  const [editingProduct, setEditingProduct] = useState<Product | null>(null)
  const [pName, setPName] = useState('')
  const [pSlug, setPSlug] = useState('')
  const [pBrandId, setPBrandId] = useState(1)
  const [pCategoryIds, setPCategoryIds] = useState<number[]>([1])
  const [pGen, setPGen] = useState('')
  const [pScreen, setPScreen] = useState('15.6" FHD IPS')
  const [pWeight, setPWeight] = useState(1.5)
  const [pCover, setPCover] = useState(PRESET_PRODUCT_IMAGES[0].url)
  const [pDesc, setPDesc] = useState('')
  const [pHighlights, setPHighlights] = useState('')
  const [pLimitations, setPLimitations] = useState('')

  // Variant modal state
  const [variantModalProduct, setVariantModalProduct] = useState<Product | null>(null)
  const [editingVariant, setEditingVariant] = useState<ProductVariant | null>(null)
  const [vSku, setVSku] = useState('')
  const [vCpuId, setVCpuId] = useState(1)
  const [vGpuId, setVGpuId] = useState(1)
  const [vRam, setVRam] = useState(16)
  const [vSsd, setVSsd] = useState(512)
  const [vColor, setVColor] = useState('Bạc')
  const [vListPrice, setVListPrice] = useState(16_900_000)
  const [vSalePrice, setVSalePrice] = useState<string>('')
  const [vWarranty, setVWarranty] = useState(12)

  const openCreateProduct = () => {
    setEditingProduct(null)
    setPName('')
    setPSlug('')
    setPBrandId(state.brands[0]?.id ?? 1)
    setPCategoryIds([state.categories[0]?.id ?? 1])
    setPGen('2026')
    setPScreen('15.6" FHD IPS')
    setPWeight(1.5)
    setPCover(PRESET_PRODUCT_IMAGES[0].url)
    setPDesc('')
    setPHighlights('')
    setPLimitations('')
    setError('')
    setProductModalOpen(true)
  }

  const openEditProduct = (p: Product) => {
    setEditingProduct(p)
    setPName(p.name)
    setPSlug(p.slug)
    setPBrandId(p.brandId)
    setPCategoryIds([...p.categoryIds])
    setPGen(p.generation)
    setPScreen(p.screen)
    setPWeight(p.weightKg)
    setPCover(mockStore.getProductCoverImage(p.id))
    setPDesc(p.description)
    setPHighlights(p.highlights)
    setPLimitations(p.limitations)
    setError('')
    setProductModalOpen(true)
  }

  const handleSaveProduct = async () => {
    setError('')
    try {
      const saved = await saveAdminProduct({
        id: editingProduct?.id,
        brandId: pBrandId,
        categoryIds: pCategoryIds,
        slug: pSlug || pName.toLowerCase().replace(/\s+/g, '-'),
        name: pName,
        generation: pGen,
        screen: pScreen,
        weightKg: Number(pWeight),
        description: pDesc,
        highlights: pHighlights,
        limitations: pLimitations,
        active: editingProduct?.active ?? true,
        coverImageUrl: pCover,
      })
      setProductModalOpen(false)
      setExpanded(prev => ({ ...prev, [saved.id]: true }))
      toast(editingProduct ? `Đã cập nhật mẫu ${saved.name}.` : `Đã tạo mẫu ${saved.name}.`, 'success')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  const openCreateVariant = (product: Product) => {
    setVariantModalProduct(product)
    setEditingVariant(null)
    setVSku('')
    setVCpuId(state.cpus[0]?.id ?? 1)
    setVGpuId(state.gpus[0]?.id ?? 1)
    setVRam(16)
    setVSsd(512)
    setVColor('Bạc')
    setVListPrice(16_900_000)
    setVSalePrice('')
    setVWarranty(12)
    setError('')
  }

  const openEditVariant = (product: Product, v: ProductVariant) => {
    setVariantModalProduct(product)
    setEditingVariant(v)
    setVSku(v.sku)
    setVCpuId(v.cpuId)
    setVGpuId(v.gpuId)
    setVRam(v.ramGb)
    setVSsd(v.ssdGb)
    setVColor(v.color)
    setVListPrice(v.listPrice)
    setVSalePrice(v.salePrice ? String(v.salePrice) : '')
    setVWarranty(v.warrantyMonths)
    setError('')
  }

  const handleSaveVariant = async () => {
    if (!variantModalProduct) return
    setError('')
    try {
      const saved = await saveAdminVariant({
        id: editingVariant?.id,
        productId: variantModalProduct.id,
        sku: vSku,
        cpuId: vCpuId,
        gpuId: vGpuId,
        ramGb: Number(vRam),
        ssdGb: Number(vSsd),
        color: vColor,
        listPrice: Number(vListPrice),
        salePrice: vSalePrice ? Number(vSalePrice) : null,
        warrantyMonths: Number(vWarranty),
        active: editingVariant?.active ?? true,
      })
      setVariantModalProduct(null)
      toast(
        editingVariant
          ? `Đã cập nhật SKU ${saved.sku}. Các đơn hàng cũ vẫn giữ giá & bảo hành lúc đặt.`
          : `Đã thêm SKU ${saved.sku} (tồn kho ban đầu = 0, hãy nhập lô ở trang Tồn kho).`,
        'success',
      )
    } catch (err) {
      setError(normalizeApiError(err).message)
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

      <div className="space-y-3">
        {state.products.map(p => {
          const brand = state.brands.find(b => b.id === p.brandId)?.name ?? ''
          const variants = state.variants.filter(v => v.productId === p.id)
          const isOpen = Boolean(expanded[p.id])

          return (
            <Card key={p.id} className="overflow-hidden">
              <div className="flex flex-wrap items-center justify-between gap-3 p-4">
                <button
                  type="button"
                  onClick={() => setExpanded(prev => ({ ...prev, [p.id]: !isOpen }))}
                  className="flex items-center gap-3 text-left cursor-pointer"
                >
                  {isOpen ? <ChevronDown size={18} className="text-slate-400" /> : <ChevronRight size={18} className="text-slate-400" />}
                  <img
                    src={mockStore.getProductCoverImage(p.id)}
                    alt={p.name}
                    className="h-11 w-16 rounded-lg border border-slate-100 bg-slate-50 object-cover"
                  />
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-bold text-slate-900">{p.name}</span>
                      <Badge tone="blue">{brand}</Badge>
                      <Badge tone="slate">{variants.length} SKU</Badge>
                    </div>
                    <p className="text-xs text-slate-500">
                      {p.generation} · {p.screen} · {p.weightKg} kg
                    </p>
                  </div>
                </button>

                <div className="flex items-center gap-2">
                  <Button size="sm" variant="outline" onClick={() => openEditProduct(p)}>
                    Sửa mẫu
                  </Button>
                  <Button size="sm" onClick={() => openCreateVariant(p)}>
                    <Plus size={14} /> Thêm SKU
                  </Button>
                </div>
              </div>

              {isOpen && (
                <div className="border-t border-slate-100 bg-slate-50/70 p-4">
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
                        {variants.map(v => {
                          const inv = mockStore.getSkuInventory(v.id)
                          const price = effectiveVariantPrice(v.listPrice, v.salePrice)
                          return (
                            <tr key={v.id}>
                              <td className="px-3 py-2.5"><SkuTag sku={v.sku} /></td>
                              <td className="px-3 py-2.5 text-slate-700">{mockStore.formatVariantConfig(v)}</td>
                              <td className="px-3 py-2.5 text-right"><MoneyText amount={price} className="text-blue-700" /></td>
                              <td className="px-3 py-2.5 text-center">{v.warrantyMonths}T</td>
                              <td className="px-3 py-2.5 text-right font-code font-bold">{inv.availableQty}</td>
                              <td className="px-3 py-2.5">
                                <Badge tone={v.active ? 'emerald' : 'slate'}>{v.active ? 'Đang bán' : 'Ngừng bán'}</Badge>
                              </td>
                              <td className="px-3 py-2.5 text-right">
                                <div className="flex justify-end gap-1.5">
                                  <Button size="sm" variant="outline" onClick={() => openEditVariant(p, v)}>
                                    Sửa
                                  </Button>
                                  <Button
                                    size="sm"
                                    variant={v.active ? 'outline' : 'primary'}
                                    onClick={() => void toggleAdminVariantActive(v.id)}
                                  >
                                    {v.active ? 'Ẩn' : 'Mở bán'}
                                  </Button>
                                </div>
                              </td>
                            </tr>
                          )
                        })}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </Card>
          )
        })}
      </div>

      {/* Product Modal */}
      <Modal
        open={productModalOpen}
        onClose={() => setProductModalOpen(false)}
        title={editingProduct ? `Sửa mẫu ${editingProduct.name}` : 'Thêm mẫu laptop mới'}
        maxWidth="max-w-2xl"
      >
        <div className="space-y-3 text-xs">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block font-semibold">Tên mẫu *</label>
              <input value={pName} onChange={e => setPName(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Slug URL *</label>
              <input value={pSlug} onChange={e => setPSlug(e.target.value)} placeholder="laptop-a15" className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Hãng</label>
              <select value={pBrandId} onChange={e => setPBrandId(Number(e.target.value))} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm">
                {state.brands.map(b => (
                  <option key={b.id} value={b.id}>{b.name}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">Thế hệ / Màn hình</label>
              <div className="grid grid-cols-2 gap-2">
                <input value={pGen} onChange={e => setPGen(e.target.value)} placeholder="Gen 13" className="rounded-xl border border-slate-300 px-3 py-2 text-sm" />
                <input value={pScreen} onChange={e => setPScreen(e.target.value)} placeholder='15.6" FHD' className="rounded-xl border border-slate-300 px-3 py-2 text-sm" />
              </div>
            </div>
          </div>

          <div>
            <label className="mb-1 block font-semibold">Danh mục (chọn ít nhất 1)</label>
            <div className="flex flex-wrap gap-2">
              {state.categories.map(c => {
                const checked = pCategoryIds.includes(c.id)
                return (
                  <button
                    key={c.id}
                    type="button"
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
              <label className="mb-1 block font-semibold">Chọn ảnh đại diện cục bộ hoặc dán URL</label>
              <select value={pCover} onChange={e => setPCover(e.target.value)} className="mb-2 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm">
                {PRESET_PRODUCT_IMAGES.map(img => (
                  <option key={img.url} value={img.url}>{img.label}</option>
                ))}
              </select>
              <input value={pCover} onChange={e => setPCover(e.target.value)} className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-xs" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Khối lượng (kg)</label>
              <input type="number" step="0.05" value={pWeight} onChange={e => setPWeight(Number(e.target.value))} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
          </div>

          <div>
            <label className="mb-1 block font-semibold">Mô tả chung</label>
            <textarea rows={2} value={pDesc} onChange={e => setPDesc(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="mb-1 block font-semibold">Điểm mạnh</label>
              <textarea rows={2} value={pHighlights} onChange={e => setPHighlights(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Hạn chế</label>
              <textarea rows={2} value={pLimitations} onChange={e => setPLimitations(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" onClick={() => setProductModalOpen(false)}>Hủy</Button>
            <Button onClick={() => void handleSaveProduct()}>Lưu mẫu laptop</Button>
          </div>
        </div>
      </Modal>

      {/* Variant Modal */}
      <Modal
        open={Boolean(variantModalProduct)}
        onClose={() => setVariantModalProduct(null)}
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
              <input value={vSku} onChange={e => setVSku(e.target.value.toUpperCase())} placeholder="A32T" className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Màu sắc</label>
              <input value={vColor} onChange={e => setVColor(e.target.value)} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">CPU chuẩn</label>
              <select value={vCpuId} onChange={e => setVCpuId(Number(e.target.value))} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm">
                {state.cpus.map(c => (
                  <option key={c.id} value={c.id}>{c.model}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">GPU chuẩn</label>
              <select value={vGpuId} onChange={e => setVGpuId(Number(e.target.value))} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm">
                {state.gpus.map(g => (
                  <option key={g.id} value={g.id}>{g.model}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">RAM (GB)</label>
              <select value={vRam} onChange={e => setVRam(Number(e.target.value))} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm">
                <option value={8}>8 GB</option>
                <option value={16}>16 GB</option>
                <option value={32}>32 GB</option>
                <option value={64}>64 GB</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">SSD ({formatSsd(vSsd)})</label>
              <select value={vSsd} onChange={e => setVSsd(Number(e.target.value))} className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm">
                <option value={256}>256 GB</option>
                <option value={512}>512 GB</option>
                <option value={1024}>1 TB (1024 GB)</option>
                <option value={2048}>2 TB (2048 GB)</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block font-semibold">Giá niêm yết (VND) *</label>
              <input type="number" value={vListPrice} onChange={e => setVListPrice(Number(e.target.value))} className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Giá khuyến mãi (tùy chọn)</label>
              <input type="number" value={vSalePrice} onChange={e => setVSalePrice(e.target.value)} placeholder="Bỏ trống nếu không giảm" className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label className="mb-1 block font-semibold">Bảo hành (tháng)</label>
              <input type="number" value={vWarranty} onChange={e => setVWarranty(Number(e.target.value))} className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" onClick={() => setVariantModalProduct(null)}>Hủy</Button>
            <Button onClick={() => void handleSaveVariant()}>Lưu cấu hình SKU</Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
