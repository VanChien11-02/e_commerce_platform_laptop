import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ShoppingBag } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, EmptyState, ErrorBanner, ListSkeleton, useToast } from '../../../shared/ui'
import { addCartItem, cartQueryKey, deleteCartItem, fetchCart, updateCartItemQty } from '../api'
import { canOpenCheckout } from '../cartAccess'
import { summarizeCart } from '../cartSummary'
import { CartItemRow } from '../components/CartItemRow'
import { CartSummary } from '../components/CartSummary'
import { CartProductPicker } from '../components/CartProductPicker'

type Action = { kind: 'add'; variantId: number; quantity: number }
  | { kind: 'update'; id: number; quantity: number } | { kind: 'delete'; id: number }

export function CartPage() {
  const mockVersion = useStoreVersion()
  const { user } = useAuth()
  const { toast } = useToast()
  const cache = useQueryClient()
  const [pickerOpen, setPickerOpen] = useState(false)
  const demo = isModuleMockEnabled('cart')
  const cart = useQuery({ queryKey: cartQueryKey(user?.id, mockVersion), queryFn: () => fetchCart(user!.id),
    enabled: user?.role === 'CUSTOMER', retry: false })
  const action = useMutation({
    retry: false,
    mutationFn: (value: Action) => value.kind === 'add' ? addCartItem(user!.id, value.variantId, value.quantity)
      : value.kind === 'update' ? updateCartItemQty(user!.id, value.id, value.quantity) : deleteCartItem(user!.id, value.id),
    onSuccess: async (_, value) => {
      setPickerOpen(false)
      toast(value.kind === 'add' ? 'Đã thêm vào giỏ hàng.' : value.kind === 'delete' ? 'Đã xóa khỏi giỏ.' : 'Đã cập nhật số lượng.', 'success')
      await cache.invalidateQueries({ queryKey: ['cart'] })
    },
    onError: async () => {
      await Promise.all([
        cache.invalidateQueries({ queryKey: ['cart'] }),
        cache.invalidateQueries({ queryKey: ['cart-variant-choices'] }),
        cache.invalidateQueries({ queryKey: ['cart-product-choices'] }),
      ])
    },
  })
  if (!user) return null
  const lines = cart.data ?? []
  const { subtotal, itemCount, hasStockIssue } = summarizeCart(lines)
  const error = action.error ? normalizeApiError(action.error) : undefined

  return <div className="container-app space-y-6 py-8">
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div><h1 className="text-2xl font-extrabold text-slate-900">Giỏ hàng của bạn</h1>
        <p className="mt-1 text-sm text-slate-600">Giỏ hàng chưa giữ máy. Giá và số lượng có thể bán được cập nhật theo từng SKU.</p></div>
      {!demo && <Button disabled={action.isPending} onClick={() => { action.reset(); setPickerOpen(true) }}>Thêm laptop</Button>}
    </div>
    {cart.isLoading && <ListSkeleton rows={3} label="Đang tải giỏ hàng…" />}
    {cart.error && <div className="space-y-2"><ErrorBanner message={normalizeApiError(cart.error).message} />
      <Button variant="outline" onClick={() => void cart.refetch()}>Thử lại</Button></div>}
    {error && !pickerOpen && <ErrorBanner message={error.message + (error.fieldErrors?.quantity ? ' ' + error.fieldErrors.quantity : '')} onDismiss={() => action.reset()} />}
    {cart.data && (lines.length === 0 ? <EmptyState icon={<ShoppingBag size={24} />} title="Giỏ hàng hiện đang trống"
      description="Chọn cấu hình laptop phù hợp để thêm vào giỏ."
      action={demo ? <Link to="/products"><Button>Khám phá danh mục laptop</Button></Link>
        : <Button onClick={() => { action.reset(); setPickerOpen(true) }}>Chọn laptop</Button>} />
      : <div className="grid gap-6 lg:grid-cols-12">
        <div className="space-y-3 lg:col-span-8">{lines.map(line => <CartItemRow key={line.id} line={line}
          busy={action.isPending} linkToProduct={demo}
          onUpdateQty={quantity => action.mutate({ kind: 'update', id: line.id, quantity })}
          onRemove={() => action.mutate({ kind: 'delete', id: line.id })} />)}</div>
        <div className="lg:col-span-4"><CartSummary itemCount={itemCount} subtotal={subtotal} hasStockIssue={hasStockIssue}
          checkoutEnabled={canOpenCheckout()} shippingQuoted={!demo} allowItemSelection={!demo && lines.some(line => line.active && line.availableQty >= line.quantity && line.lineTotal !== null)} /></div>
      </div>)}
    {!demo && <CartProductPicker key={pickerOpen ? 'open' : 'closed'} open={pickerOpen} busy={action.isPending} error={error}
      onClose={() => { if (!action.isPending) { setPickerOpen(false); action.reset() } }}
      onAdd={(variantId, quantity) => action.mutate({ kind: 'add', variantId, quantity })} />}
  </div>
}
