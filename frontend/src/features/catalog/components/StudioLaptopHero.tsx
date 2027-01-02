import { useQuery } from '@tanstack/react-query'
import { ArrowDown, ArrowLeft, ArrowRight, Check, Copy, Mouse, SlidersHorizontal } from 'lucide-react'
import { useLayoutEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { useToast } from '../../../shared/ui'
import { effectiveVariantPrice, formatSsd, formatVnd } from '../../../shared/utils/format'
import { fetchProductDetail } from '../api'
import { getLaptopPose } from '../utils/laptopPose'
import { StudioLaptop } from './StudioLaptop'
import './studioLaptop.css'

const HERO_TARGETS = [
  {
    slug: 'dell-a15-gen13',
    realSku: 'A15-32',
    mockSku: 'A32',
    description: 'Chỉ 1,4 kg, gọn nhẹ để mang theo từ giảng đường đến văn phòng.',
  },
  {
    slug: 'lenovo-b14-pro',
    realSku: 'B14-32',
    mockSku: 'B32',
    description: 'Màn hình OLED 2.8K sắc nét trong thân máy mỏng nhẹ, dễ mang theo.',
  },
  {
    slug: 'asus-studio-c16',
    realSku: 'C16-16G',
    mockSku: 'C16G',
    description: 'Đồ họa RTX 4060 cho dựng phim, thiết kế 3D và chơi game.',
  },
] as const

interface HeroSlide {
  sku: string
  slug: string
  productName: string
  description: string
  cpuModel: string
  ramGb: number
  ssdGb: number
  price: number
  stock: number
  screen: string | null
  warrantyMonths: number
}

async function fetchRealHeroSlides(): Promise<HeroSlide[]> {
  const results = await Promise.allSettled(HERO_TARGETS.map(target => fetchProductDetail(target.slug)))
  const slides: HeroSlide[] = []
  results.forEach((result, idx) => {
    if (result.status !== 'fulfilled' || !result.value) return
    const target = HERO_TARGETS[idx]
    const detail = result.value
    const variant =
      detail.variants.find(v => v.sku === target.realSku && (v.active ?? true)) ??
      detail.variants.find(v => v.active ?? true) ??
      detail.variants[0]
    if (!variant) return
    slides.push({
      sku: variant.sku,
      slug: detail.slug,
      productName: detail.name,
      description: target.description,
      cpuModel: variant.cpuModel,
      ramGb: variant.ramGb,
      ssdGb: variant.ssdGb,
      price: variant.effectivePrice,
      stock: variant.availableQty,
      screen: detail.screen,
      warrantyMonths: variant.warrantyMonths,
    })
  })
  return slides
}

function readMockHeroSlides(): HeroSlide[] {
  const { variants, products, cpus } = mockStore.getState()
  return HERO_TARGETS.flatMap(({ mockSku, description }) => {
    const variant = variants.find(v => v.sku === mockSku && v.active)
    const product = variant && products.find(p => p.id === variant.productId && p.active)
    if (!variant || !product) return []
    return [{
      sku: variant.sku,
      slug: product.slug,
      productName: product.name,
      description,
      cpuModel: cpus.find(c => c.id === variant.cpuId)?.model ?? '—',
      ramGb: variant.ramGb,
      ssdGb: variant.ssdGb,
      price: effectiveVariantPrice(variant.listPrice, variant.salePrice),
      stock: mockStore.getSkuInventory(variant.id).availableQty,
      screen: product.screen ?? null,
      warrantyMonths: variant.warrantyMonths,
    }]
  })
}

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
  const isMock = isModuleMockEnabled('catalog')
  const [index, setIndex] = useState(0)

  const realSlidesQuery = useQuery({
    queryKey: ['catalog', 'hero-slides'],
    queryFn: fetchRealHeroSlides,
    enabled: !isMock,
    staleTime: 60_000,
  })

  const slides = isMock ? readMockHeroSlides() : (realSlidesQuery.data ?? [])
  const { trackRef, stageRef } = useLaptopScroll(slides.length > 0)

  if (!slides.length) {
    if (!isMock && realSlidesQuery.isPending) {
      return (
        <section className="studio-track py-16 text-center text-sm text-slate-300" aria-label="Laptop nổi bật">
          Đang tải laptop nổi bật...
        </section>
      )
    }
    return null
  }

  const current = index % slides.length
  const slide = slides[current]

  const switchSlide = (direction: number) => {
    setIndex(i => (i + direction + slides.length) % slides.length)
  }

  return (
    <section
      ref={trackRef}
      className="studio-track"
      aria-label="Laptop nổi bật"
      onKeyDown={event => {
        if (event.key === 'ArrowLeft') switchSlide(-1)
        if (event.key === 'ArrowRight') switchSlide(1)
      }}
    >
      <div ref={stageRef} className="studio-stage" data-sku={slide.sku}>
        <div className="studio-layout container-app">
          {showPromo && <PromoTicket />}
          <div className="studio-copy">
            <div key={slide.sku} className="studio-copy-swap" aria-live="polite" aria-atomic="true">
              <div className="studio-label">Laptop nổi bật <span>/</span> {slide.sku}</div>
              <h1>{slide.productName}</h1>
              <p className="studio-description">{slide.description}</p>
              <dl className="studio-specs">
                <div><dt>CPU</dt><dd>{slide.cpuModel}</dd></div>
                <div><dt>RAM</dt><dd>{slide.ramGb} GB</dd></div>
                <div><dt>SSD</dt><dd>{formatSsd(slide.ssdGb)}</dd></div>
              </dl>
              <div className="studio-price tabular-nums">
                {formatVnd(slide.price)}
                <span className={slide.stock <= 0 ? 'text-rose-300' : slide.stock === 1 ? 'text-amber-300' : 'text-emerald-300'}>
                  {slide.stock <= 0 ? 'Tạm hết hàng' : slide.stock === 1 ? 'Chỉ còn 1 máy' : `Còn ${slide.stock} máy`}
                </span>
              </div>
            </div>
            <div className="studio-actions">
              <Link to={`/products/${slide.slug}?sku=${slide.sku}`} className="tactile-btn">
                Xem cấu hình <ArrowRight size={17} />
              </Link>
              <a href="#home-catalog"><SlidersHorizontal size={16} /> Lọc máy</a>
            </div>
          </div>

          <StudioLaptop sku={slide.sku} onNext={() => switchSlide(1)} />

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
          <div className="studio-details">
            {slide.screen ?? '—'} <span>·</span> Bảo hành {slide.warrantyMonths} tháng
          </div>
        </div>
      </div>
    </section>
  )
}
