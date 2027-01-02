import { ArrowDown, ArrowLeft, ArrowRight, Check, Copy, Mouse, SlidersHorizontal } from 'lucide-react'
import { useLayoutEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { useToast } from '../../../shared/ui'
import { effectiveVariantPrice, formatSsd, formatVnd } from '../../../shared/utils/format'
import { getLaptopPose } from '../utils/laptopPose'
import { StudioLaptop } from './StudioLaptop'
import './studioLaptop.css'

const HERO_SKUS = [
  { sku: 'A32', description: 'Chỉ 1,4 kg, gọn nhẹ để mang theo từ giảng đường đến văn phòng.' },
  { sku: 'B32', description: 'Màn hình OLED 2.8K sắc nét trong thân máy mỏng nhẹ, dễ mang theo.' },
  { sku: 'C16G', description: 'Đồ họa RTX 4060 cho dựng phim, thiết kế 3D và chơi game.' },
]

function useLaptopScroll(enabled: boolean) {
  const trackRef = useRef<HTMLElement>(null)
  const stageRef = useRef<HTMLDivElement>(null)

  useLayoutEffect(() => {
    if (!enabled) return
    const track = trackRef.current!
    const stage = stageRef.current!
    let frame = 0
    let lastProgress = -1

    function update() {
      frame = 0
      // The sticky stage moves inside its own track, independently of header height.
      const pose = getLaptopPose(stage.offsetTop, track.offsetHeight - stage.offsetHeight)
      if (pose.progress === lastProgress) return
      lastProgress = pose.progress
      stage.style.setProperty('--progress', String(pose.progress))
      stage.style.setProperty('--lid-angle', `${pose.opening - 90}deg`)
      stage.style.setProperty('--yaw', `${pose.yaw}deg`)
      stage.dataset.open = String(pose.progress > 0.95)
    }

    const queueUpdate = () => {
      if (!frame) frame = requestAnimationFrame(update)
    }
    update()
    const observer = new ResizeObserver(queueUpdate)
    observer.observe(track)
    observer.observe(stage)
    window.addEventListener('scroll', queueUpdate, { passive: true })
    return () => {
      window.removeEventListener('scroll', queueUpdate)
      observer.disconnect()
      cancelAnimationFrame(frame)
    }
  }, [enabled])

  return { trackRef, stageRef }
}

function PromoTicket() {
  const { toast } = useToast()
  const [copied, setCopied] = useState(false)

  async function copyCode() {
    try {
      await navigator.clipboard.writeText('LAP300')
      setCopied(true)
      toast('Đã sao chép mã LAP300. Giảm 300.000 đ cho đơn từ 15 triệu.', 'success')
    } catch {
      toast('Không thể sao chép tự động. Nhập mã LAP300 khi đặt hàng.', 'info')
    }
  }

  return (
    <button
      type="button"
      className="studio-ticket"
      onClick={copyCode}
      onBlur={() => setCopied(false)}
      aria-label="Sao chép mã LAP300, giảm 300.000 đ cho đơn từ 15 triệu"
    >
      <span className="flex items-center justify-center gap-2 font-code font-bold">
        LAP300 {copied ? <Check size={15} /> : <Copy size={14} />}
      </span>
      <span className="studio-discount">Giảm 300.000 đ</span>
    </button>
  )
}

export function StudioLaptopHero({ showPromo }: { showPromo: boolean }) {
  useStoreVersion()
  const [index, setIndex] = useState(0)
  const { variants, products, cpus } = mockStore.getState()
  const slides = HERO_SKUS.flatMap(({ sku, description }) => {
    const variant = variants.find(v => v.sku === sku && v.active)
    const product = variant && products.find(p => p.id === variant.productId && p.active)
    return variant && product ? [{ variant, product, description }] : []
  })
  const { trackRef, stageRef } = useLaptopScroll(slides.length > 0)
  if (!slides.length) return null
  const current = index % slides.length
  const { variant, product, description } = slides[current]
  const cpu = cpus.find(c => c.id === variant.cpuId)?.model
  const price = effectiveVariantPrice(variant.listPrice, variant.salePrice)
  const stock = mockStore.getSkuInventory(variant.id).availableQty

  const switchSlide = (direction: number) => {
    setIndex(i => (i + direction + slides.length) % slides.length)
  }

  return (
    <section ref={trackRef} className="studio-track" aria-label="Laptop nổi bật">
      <div ref={stageRef} className="studio-stage" data-sku={variant.sku}>
        <div className="studio-layout container-app">
          {showPromo && <PromoTicket />}
          <div className="studio-copy">
            <div aria-live="polite" aria-atomic="true">
              <div className="studio-label">Laptop nổi bật <span>/</span> {variant.sku}</div>
              <h1>{product.name}</h1>
              <p className="studio-description">{description}</p>
              <dl className="studio-specs">
                <div><dt>CPU</dt><dd>{cpu}</dd></div>
                <div><dt>RAM</dt><dd>{variant.ramGb} GB</dd></div>
                <div><dt>SSD</dt><dd>{formatSsd(variant.ssdGb)}</dd></div>
              </dl>
              <div className="studio-price tabular-nums">
                {formatVnd(price)}
                <span className={stock <= 0 ? 'text-rose-300' : stock === 1 ? 'text-amber-300' : 'text-emerald-300'}>
                  {stock <= 0 ? 'Tạm hết hàng' : stock === 1 ? 'Chỉ còn 1 máy' : `Còn ${stock} máy`}
                </span>
              </div>
            </div>
            <div className="studio-actions">
              <Link to={`/products/${product.slug}?sku=${variant.sku}`} className="tactile-btn">
                Xem cấu hình <ArrowRight size={17} />
              </Link>
              <a href="#home-catalog"><SlidersHorizontal size={16} /> Lọc máy</a>
            </div>
          </div>

          <StudioLaptop sku={variant.sku} onNext={() => switchSlide(1)} />

          <div className="studio-controls">
            <button type="button" onClick={() => switchSlide(-1)} aria-label="Mẫu trước">
              <ArrowLeft size={19} />
            </button>
            <button type="button" onClick={() => switchSlide(1)} aria-label="Mẫu tiếp theo">
              <ArrowRight size={19} />
            </button>
            <span className="font-code">0{current + 1} <span>/ 0{slides.length}</span></span>
          </div>
          <a
            className="studio-hint"
            href="#home-catalog"
            onClick={event => {
              const stage = stageRef.current!
              if (stage.dataset.open === 'true') return
              event.preventDefault()
              const remaining = trackRef.current!.getBoundingClientRect().bottom - stage.getBoundingClientRect().bottom
              window.scrollBy({ top: remaining, behavior: 'smooth' })
            }}
          >
            <Mouse size={18} />
            <span>Cuộn để mở máy</span><span>Cuộn để xem danh mục</span>
            <ArrowDown size={14} />
          </a>
          <div className="studio-details">{product.screen} <span>·</span> Bảo hành {variant.warrantyMonths} tháng</div>
        </div>
      </div>
    </section>
  )
}
