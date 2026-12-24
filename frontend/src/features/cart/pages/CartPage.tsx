import { ShoppingBag } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, EmptyState, ErrorBanner, useToast } from '../../../shared/ui'
import { deleteCartItem, updateCartItemQty } from '../api'
import { CartItemRow } from '../components/CartItemRow'
import { CartSummary } from '../components/CartSummary'

export function CartPage() {
  useStoreVersion()
  const { user } = useAuth()
  const { toast } = useToast()
  const [error, setError] = useState('')

  if (!user) return null

  const lines = mockStore.getCart(user.id)
  const subtotal = lines.reduce((sum, l) => sum + l.lineTotal, 0)
  const itemCount = lines.reduce((sum, l) => sum + l.quantity, 0)
  const hasStockIssue = lines.some(l => l.quantity > l.availableQty || l.availableQty <= 0)

  const handleQty = async (cartItemId: number, nextQty: number) => {
    setError('')
    try {
      await updateCartItemQty(user.id, cartItemId, nextQty)
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  const handleRemove = async (cartItemId: number, sku: string) => {
    setError('')
    await deleteCartItem(user.id, cartItemId)
    toast(`Đã xóa ${sku} khỏi giỏ hàng.`, 'info')
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div>
        <h1 className="text-2xl font-extrabold text-slate-900">Giỏ hàng của bạn</h1>
        <p className="mt-1 text-sm text-slate-600">
          Hai cấu hình khác nhau của cùng mẫu máy (vd: A16 và A32) được hiển thị thành hai dòng riêng biệt.
        </p>
      </div>

      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      {lines.length === 0 ? (
        <EmptyState
          icon={<ShoppingBag size={24} />}
          title="Giỏ hàng hiện đang trống"
          description="Hãy chọn cấu hình laptop phù hợp từ danh mục sản phẩm để thêm vào giỏ."
          action={
            <Link to="/products">
              <Button>Khám phá danh mục laptop</Button>
            </Link>
          }
        />
      ) : (
        <div className="grid gap-6 lg:grid-cols-12">
          <div className="space-y-3 lg:col-span-8">
            {lines.map(line => (
              <CartItemRow
                key={line.id}
                line={line}
                onUpdateQty={nextQty => void handleQty(line.id, nextQty)}
                onRemove={() => void handleRemove(line.id, line.variant.sku)}
              />
            ))}
          </div>
          <div className="lg:col-span-4">
            <CartSummary itemCount={itemCount} subtotal={subtotal} hasStockIssue={hasStockIssue} />
          </div>
        </div>
      )}
    </div>
  )
}
