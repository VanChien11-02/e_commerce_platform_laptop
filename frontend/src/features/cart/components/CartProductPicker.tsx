import { useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { normalizeApiError, type ApiError } from '../../../shared/api/httpClient'
import { Button, ErrorBanner, Modal, MoneyText } from '../../../shared/ui'
import { fetchCartProductChoices, fetchCartVariantChoices } from '../api'

const inputStyle = 'w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm disabled:bg-slate-100'

export function CartProductPicker({ open, busy, error, onClose, onAdd }: {
  open: boolean; busy: boolean; error?: ApiError; onClose: () => void
  onAdd: (variantId: number, quantity: number) => void
}) {
  const [slug, setSlug] = useState('')
  const [variantId, setVariantId] = useState<number>()
  const [quantity, setQuantity] = useState('1')
  const products = useQuery({ queryKey: ['cart-product-choices'], queryFn: fetchCartProductChoices,
    enabled: open, retry: false, refetchOnMount: 'always' })
  const variants = useQuery({ queryKey: ['cart-variant-choices', slug], queryFn: () => fetchCartVariantChoices(slug),
    enabled: open && !!slug, retry: false, refetchOnMount: 'always' })
  const selected = variants.data?.find(variant => variant.id === variantId)
  const count = Number(quantity)
  const valid = Number.isInteger(count) && count > 0 && count <= 2147483647
  const safePrice = selected && Number.isSafeInteger(selected.effectivePrice) && selected.effectivePrice > 0
  const canAdd = valid && selected && safePrice && selected.effectivePrice <= Number.MAX_SAFE_INTEGER / count && count <= selected.availableQty && !busy
  const submit = (event: FormEvent) => { event.preventDefault(); if (canAdd) onAdd(selected.id, count) }

  return <Modal open={open} title="Thêm laptop vào giỏ" onClose={onClose}>
    <form className="space-y-4" onSubmit={submit}>
      <p className="text-xs text-slate-500">Chọn mẫu và cấu hình có sẵn. Thêm vào giỏ chưa giữ máy.</p>
      {error && <ErrorBanner message={error.message + (error.fieldErrors?.quantity ? ' ' + error.fieldErrors.quantity : '')} />}
      {products.isLoading && <p role="status">Đang tải laptop…</p>}
      {products.error && <div className="space-y-2"><ErrorBanner message={normalizeApiError(products.error).message} />
        <Button variant="outline" onClick={() => void products.refetch()}>Tải lại danh sách</Button></div>}
      {products.data?.length === 0 && <p>Hiện chưa có laptop còn hàng. Vui lòng quay lại sau.</p>}
      <fieldset disabled={busy} className="space-y-4">
        <div><label htmlFor="cart-product" className="mb-1 block text-sm font-semibold">Mẫu laptop</label>
          <select id="cart-product" value={slug} className={inputStyle}
            onChange={e => { setSlug(e.target.value); setVariantId(undefined); setQuantity('1') }}>
            <option value="">Chọn mẫu laptop</option>
            {products.data?.map(product => <option key={product.productId} value={product.slug}>{product.name}</option>)}
          </select></div>
        {slug && <>
          {variants.isLoading && <p role="status">Đang tải cấu hình…</p>}
          {variants.error && <div className="space-y-2"><ErrorBanner message={normalizeApiError(variants.error).message} />
            <Button variant="outline" onClick={() => void variants.refetch()}>Tải lại cấu hình</Button></div>}
          <div><label htmlFor="cart-variant" className="mb-1 block text-sm font-semibold">Cấu hình</label>
            <select id="cart-variant" value={variantId ?? ''} className={inputStyle}
              onChange={e => setVariantId(e.target.value ? Number(e.target.value) : undefined)}>
              <option value="">Chọn cấu hình</option>
              {variants.data?.map(variant => <option key={variant.id} value={variant.id} disabled={variant.availableQty <= 0}>
                {variant.sku} · {variant.cpuModel} · {variant.ramGb} GB / {variant.ssdGb} GB · {variant.color}
                {variant.availableQty <= 0 ? ' · Hết hàng' : ''}
              </option>)}
            </select></div>
        </>}
        {selected && <p className="text-sm">{safePrice ? <MoneyText amount={selected.effectivePrice} /> : 'Cần kiểm tra lại giá'} · Còn {selected.availableQty} máy</p>}
        <div><label htmlFor="cart-quantity" className="mb-1 block text-sm font-semibold">Số lượng</label>
          <input id="cart-quantity" className={inputStyle} type="number" min="1" step="1" max={selected ? Math.min(2147483647, selected.availableQty) : 2147483647}
            value={quantity} onChange={e => setQuantity(e.target.value)} /></div>
        <div className="flex justify-end gap-2"><Button variant="outline" onClick={onClose}>Hủy</Button>
          <Button type="submit" disabled={!canAdd}>{busy ? 'Đang thêm…' : 'Thêm vào giỏ'}</Button></div>
      </fieldset>
    </form>
  </Modal>
}
