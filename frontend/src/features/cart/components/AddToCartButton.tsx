import { ArrowRight, CircleCheck, LoaderCircle, ShoppingBag, X } from 'lucide-react'
import { useEffect, useLayoutEffect, useRef, useState, type RefObject } from 'react'
import { Link } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { mockStore } from '../../../shared/mock/mockStore'
import { Button, MoneyText } from '../../../shared/ui'
import { cartFlight } from '../cartFlight'
import './addToCart.css'

export interface CartReceiptLine {
  quantity: number
  lineTotal: number | null
  availableQty: number
}

interface AddToCartButtonProps {
  sku: string
  userId?: number
  photo: RefObject<HTMLImageElement | null>
  onAdd: () => boolean | Promise<boolean>
  cartLines?: CartReceiptLine[]
}

export function AddToCartButton({ sku, userId, photo, onAdd, cartLines }: AddToCartButtonProps) {
  const [phase, setPhase] = useState<'idle' | 'submitting' | 'flying' | 'added'>('idle')
  const [receipt, setReceipt] = useState<{ image: string; nearBottom: boolean } | null>(null)
  const locked = useRef(false)
  const control = useRef<HTMLDivElement>(null)
  const flyer = useRef<HTMLImageElement>(null)
  const cart = receipt
    ? (cartLines ?? (isModuleMockEnabled('cart') && userId != null ? mockStore.getCart(userId) : []))
    : []
  const hasStockIssue = cart.some(line => line.quantity > line.availableQty)

  async function handleClick() {
    if (locked.current) return
    locked.current = true
    setReceipt(null)
    setPhase('submitting')

    let added = false
    try {
      added = await onAdd()
    } catch {
      added = false
    }

    if (!added) {
      locked.current = false
      setPhase('idle')
      return
    }

    const image = photo.current?.src ?? ''
    const nearBottom = (control.current?.getBoundingClientRect().bottom ?? 0) > window.innerHeight - 160
    setReceipt({ image, nearBottom })
    const reduce = typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
    setPhase(reduce || !image ? 'added' : 'flying')
  }

  useLayoutEffect(() => {
    if (phase !== 'flying') return
    const target = document.getElementById('store-cart')
    const thumbnail = flyer.current
    if (!target || !thumbnail?.animate) {
      setPhase('added')
      return
    }

    const { startX, startY, endX, endY } = cartFlight(
      photo.current?.getBoundingClientRect() ?? null,
      control.current!.getBoundingClientRect(),
      (target.querySelector('svg') ?? target).getBoundingClientRect(),
      target.closest('header')?.getBoundingClientRect().bottom ?? 0,
      window.innerHeight,
    )
    const pose = (x: number, y: number, scale: number) =>
      `translate3d(${x}px, ${y}px, 0) translate(-50%, -50%) scale(${scale})`
    const flight = thumbnail.animate([
      { transform: pose(startX, startY, 0.28), opacity: 0, easing: 'ease-out' },
      { transform: pose(startX, startY, 1.06), opacity: 1, offset: 0.29 },
      { transform: pose(startX, startY, 1), opacity: 1, offset: 0.42, easing: 'ease-in' },
      { transform: pose(startX + (endX - startX) * 0.55, startY + (endY - startY) * 0.33, 0.6), opacity: 1, offset: 0.71 },
      { transform: pose(endX, endY, 0.1), opacity: 0.9 },
    ], { duration: 800, delay: 60, fill: 'both' })
    flight.onfinish = () => {
      target.animate(
        [{ transform: 'scale(1)' }, { transform: 'scale(1.18)' }, { transform: 'scale(.96)' }, { transform: 'scale(1)' }],
        { duration: 380, easing: 'ease-out' },
      )
      setPhase('added')
    }
    return () => flight.cancel()
  }, [phase, photo])

  useEffect(() => {
    if (phase !== 'added') return
    const timeout = window.setTimeout(() => {
      locked.current = false
      setPhase('idle')
    }, 2000)
    return () => window.clearTimeout(timeout)
  }, [phase])

  function dismiss() {
    setReceipt(null)
    setPhase('idle')
    locked.current = false
  }

  const busy = phase === 'submitting' || phase === 'flying'

  return (
    <div ref={control} className="min-w-52 flex-1">
      <Button
        size="lg"
        className="w-full aria-disabled:cursor-default"
        onClick={() => void handleClick()}
        aria-busy={busy}
        aria-disabled={phase !== 'idle'}
      >
        {phase === 'idle' && <><ShoppingBag size={17} /> Thêm {sku} vào giỏ hàng</>}
        {busy && <><LoaderCircle className="motion-safe:animate-spin" size={20} /><span className="sr-only">Đang thêm vào giỏ</span></>}
        {phase === 'added' && <><CircleCheck size={19} className="cart-check" /><span>Đã thêm vào giỏ</span></>}
      </Button>
      {receipt && phase === 'flying' && (
        <img ref={flyer} src={receipt.image} className="cart-flyer" aria-hidden="true" alt="" />
      )}
      {receipt && !busy && (
        <div className="cart-receipt" data-top={receipt.nearBottom}>
          <img src={receipt.image} alt="" className="h-12 w-14 rounded-lg bg-slate-50 object-contain" />
          <div className="min-w-0 flex-1 text-xs text-slate-600" role="status">
            <span className="block font-bold text-slate-900">Đã thêm {sku}</span>
            {cart.length > 0 ? (
              <>{cart.reduce((total, line) => total + line.quantity, 0)} máy · <MoneyText amount={cart.reduce((total, line) => total + (line.lineTotal ?? 0), 0)} /></>
            ) : (
              <>Đã cập nhật giỏ hàng</>
            )}
          </div>
          <Link to={hasStockIssue ? '/cart' : '/checkout'}>
            {hasStockIssue ? 'Kiểm tra giỏ' : 'Thanh toán ngay'} <ArrowRight size={14} />
          </Link>
          <button type="button" aria-label="Đóng tóm tắt giỏ hàng" onClick={dismiss} className="cursor-pointer rounded-full p-2 text-slate-500 hover:bg-slate-100">
            <X size={16} />
          </button>
        </div>
      )}
    </div>
  )
}
