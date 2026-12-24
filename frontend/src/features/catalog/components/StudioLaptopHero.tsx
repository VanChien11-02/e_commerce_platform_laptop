import { ArrowLeft, ArrowRight } from 'lucide-react'
import { useCallback, useEffect, useRef, useState, type MouseEvent } from 'react'
import { Link } from 'react-router-dom'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { useToast } from '../../../shared/ui'
import { effectiveVariantPrice, formatSsd, formatVnd } from '../../../shared/utils/format'
import { computeMatrix3d, HERO_SCREEN_CORNERS_NORM, type Point2D } from '../utils/homography'

const SCREEN_W = 480
const SCREEN_H = 300

const HERO_SKUS = [
  {
    sku: 'A32',
    slug: 'laptop-a15',
    badgeText: 'Phổ biến cho lập trình & văn phòng',
    screenBg: 'linear-gradient(135deg, #0b1c3d 0%, #173d82 55%, #0284c7 100%)',
    tagline: '// laptop a15 · bản a32',
  },
  {
    sku: 'B32',
    slug: 'laptop-b14',
    badgeText: 'RAM 32 GB + SSD 1 TB · OLED 2.8K',
    screenBg: 'linear-gradient(135deg, #082f49 0%, #0369a1 58%, #38bdf8 100%)',
    tagline: '// ultrabook b14 · bản b32',
  },
  {
    sku: 'C16G',
    slug: 'studio-c16-rtx',
    badgeText: 'GPU rời RTX 4060 · Bảo hành 24 tháng',
    screenBg: 'linear-gradient(135deg, #090d24 0%, #1e3a8a 55%, #2563eb 100%)',
    tagline: '// studio c16 · bản c16g',
  },
] as const

export function StudioLaptopHero() {
  useStoreVersion()
  const { toast } = useToast()
  const [idx, setIdx] = useState(0)
  const [screenTransform, setScreenTransform] = useState('')
  const [screenVisible, setScreenVisible] = useState(false)
  const [flashKey, setFlashKey] = useState(0)
  const [copied, setCopied] = useState(false)

  const imgRef = useRef<HTMLImageElement | null>(null)
  const boxRef = useRef<HTMLDivElement | null>(null)

  const state = mockStore.getState()
  const slides = HERO_SKUS.map((cfg, i) => {
    const variant = state.variants.find(v => v.sku === cfg.sku) ?? state.variants[0]
    const product = state.products.find(p => p.id === variant.productId) ?? state.products[0]
    const brand = state.brands.find(b => b.id === product.brandId)?.name ?? ''
    const cpu = state.cpus.find(c => c.id === variant.cpuId)?.model ?? ''
    const inv = mockStore.getSkuInventory(variant.id)
    const price = effectiveVariantPrice(variant.listPrice, variant.salePrice)
    return {
      ...cfg,
      num: `0${i + 1} / 0${HERO_SKUS.length}`,
      brand,
      name: product.name,
      desc: product.highlights,
      screen: product.screen,
      cpu,
      ram: `${variant.ramGb} GB`,
      ssd: formatSsd(variant.ssdGb),
      price,
      stock: inv.availableQty,
      warranty: `${variant.warrantyMonths} tháng`,
    }
  })

  const item = slides[idx]

  const fitScreen = useCallback(() => {
    const img = imgRef.current
    if (!img || !img.clientWidth || !img.clientHeight) return
    const dst: Point2D[] = HERO_SCREEN_CORNERS_NORM.map(([nx, ny]) => [nx * img.clientWidth, ny * img.clientHeight])
    setScreenTransform(computeMatrix3d(SCREEN_W, SCREEN_H, dst))
    setScreenVisible(true)
  }, [])

  useEffect(() => {
    fitScreen()
    const img = imgRef.current
    if (!img || typeof ResizeObserver === 'undefined') return
    const ro = new ResizeObserver(() => fitScreen())
    ro.observe(img)
    window.addEventListener('resize', fitScreen)
    return () => {
      ro.disconnect()
      window.removeEventListener('resize', fitScreen)
    }
  }, [fitScreen])

  const switchSlide = (dir: number) => {
    setIdx(prev => (prev + dir + slides.length) % slides.length)
    setFlashKey(k => k + 1)
  }

  const handleParallax = (e: MouseEvent<HTMLElement>) => {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    const box = boxRef.current
    if (!box) return
    const r = e.currentTarget.getBoundingClientRect()
    const nx = ((e.clientX - r.left) / r.width - 0.5) * 2
    const ny = ((e.clientY - r.top) / r.height - 0.5) * 2
    box.style.transform = `scale(1.02) translate(${(-nx * 6).toFixed(1)}px, ${(-ny * 4).toFixed(1)}px)`
  }

  const resetParallax = () => {
    if (boxRef.current) {
      boxRef.current.style.transform = 'scale(1) translate(0, 0)'
    }
  }

  const copyLap300 = () => {
    void navigator.clipboard?.writeText('LAP300')
    setCopied(true)
    toast('Đã sao chép mã LAP300 (giảm 300.000 đ cho đơn từ 15 triệu).', 'success')
    setTimeout(() => setCopied(false), 1800)
  }

  return (
    <section
      onMouseMove={handleParallax}
      onMouseLeave={resetParallax}
      className="relative overflow-hidden border-b border-slate-800 bg-[#12263A] text-white select-none"
    >
      <div className="relative mx-auto aspect-[16/9] min-h-[260px] max-h-[620px] w-full overflow-hidden bg-[#112438] md:min-h-[440px]">
        {/* Faded background wordmark behind top wall */}
        <svg
          viewBox="0 0 1200 180"
          className="pointer-events-none absolute top-[3%] left-1/2 z-10 w-[92%] -translate-x-1/2 mix-blend-screen opacity-55"
          aria-hidden="true"
        >
          <defs>
            <linearGradient id="studioWmGrad" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#ffffff" stopOpacity="0.32" />
              <stop offset="65%" stopColor="#bae6fd" stopOpacity="0.10" />
              <stop offset="100%" stopColor="#0f172a" stopOpacity="0" />
            </linearGradient>
          </defs>
          <text
            x="600"
            y="138"
            textAnchor="middle"
            fill="url(#studioWmGrad)"
            fontSize="136"
            fontWeight="900"
            letterSpacing="-3"
            fontFamily="system-ui, -apple-system, sans-serif"
          >
            LAPTOP STORE
          </text>
        </svg>

        {/* Locked 16:9 studio laptop photograph + perspective-mapped live screen */}
        <div className="relative flex h-full w-full items-center justify-center">
          <div ref={boxRef} className="hero-parallax relative aspect-[16/9] w-full">
            <img
              ref={imgRef}
              src="/images/studio-laptop-hero.jpg"
              alt="Laptop Store Studio Showcase"
              onLoad={fitScreen}
              className="block h-full w-full object-cover"
            />

            <div
              onClick={() => switchSlide(1)}
              title="Click màn hình để chuyển sang mẫu laptop nổi bật tiếp theo"
              style={{
                position: 'absolute',
                left: 0,
                top: 0,
                width: `${SCREEN_W}px`,
                height: `${SCREEN_H}px`,
                transformOrigin: '0 0',
                transform: screenTransform || undefined,
                opacity: screenVisible ? 1 : 0,
              }}
              className="screen-glass z-20 cursor-pointer overflow-hidden rounded-[3px] shadow-inner"
            >
              {flashKey > 0 && (
                <div key={flashKey} className="flash-active pointer-events-none absolute inset-0 z-30 bg-white opacity-0" />
              )}
              <div className="flex h-full w-full flex-col justify-between p-6 text-white" style={{ background: item.screenBg }}>
                <div className="flex items-center justify-between text-[11px]">
                  <span className="font-code uppercase tracking-widest text-sky-200/90">
                    {item.brand} · SKU {item.sku}
                  </span>
                  <span className="rounded-full bg-white/15 px-2 py-0.5 font-semibold backdrop-blur-xs">{item.num}</span>
                </div>

                <div className="my-auto space-y-2">
                  <span className="inline-block rounded border border-sky-300/35 bg-sky-400/20 px-2.5 py-0.5 text-[11px] font-semibold text-sky-100">
                    {item.badgeText}
                  </span>
                  <h2 className="text-3xl font-black leading-none tracking-tight">{item.name}</h2>
                  <p className="font-code text-xs text-sky-100/90">
                    {item.cpu} · {item.ram} / {item.ssd} · {item.screen}
                  </p>
                </div>

                <div className="flex items-end justify-between border-t border-white/15 pt-3">
                  <div>
                    <span className="block text-[10px] uppercase tracking-wider text-sky-200/80">
                      Giá bán cấu hình {item.sku}
                    </span>
                    <span className="tabular-nums text-2xl font-black">{formatVnd(item.price)}</span>
                  </div>
                  <div className="text-right text-[11px] text-sky-100/90">
                    <div className="font-semibold">
                      {item.stock <= 0 ? 'Tạm hết hàng' : item.stock === 1 ? 'Chỉ còn 1 máy' : `Còn ${item.stock} máy`}
                    </div>
                    <div className="opacity-80">Bảo hành {item.warranty}</div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Vignettes */}
        <div className="pointer-events-none absolute inset-y-0 left-0 z-20 w-[38%] bg-gradient-to-r from-[#091625]/85 via-[#091625]/45 to-transparent" />
        <div className="pointer-events-none absolute inset-x-0 bottom-0 z-20 h-20 bg-gradient-to-t from-[#091625]/70 to-transparent" />

        {/* Left Editorial Column (md+) */}
        <div className="absolute inset-y-0 left-0 z-30 hidden w-[31%] min-w-[270px] max-w-[350px] flex-col justify-between p-6 md:flex">
          <div>
            <span className="font-code inline-flex items-center rounded-md border border-white/15 bg-slate-950/50 px-2.5 py-1 text-[11px] text-sky-300 backdrop-blur-xs">
              {item.tagline}
            </span>
          </div>

          <div className="my-auto space-y-3">
            <h1 className="text-2xl font-extrabold leading-tight tracking-tight drop-shadow-xs lg:text-3xl">
              {item.name}
            </h1>
            <p className="text-xs leading-relaxed text-slate-200/90">{item.desc}</p>
            <div className="flex flex-wrap items-center gap-2 pt-1">
              <Link
                to={`/products/${item.slug}?sku=${item.sku}`}
                className="tactile-btn rounded-lg bg-white px-4 py-2 text-xs font-bold text-slate-950"
              >
                Xem cấu hình {item.sku} →
              </Link>
              <a
                href="#home-catalog"
                className="rounded-lg border border-white/20 bg-white/10 px-3 py-2 text-xs font-semibold backdrop-blur-xs hover:bg-white/20"
              >
                Lọc máy ↓
              </a>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => switchSlide(-1)}
              className="flex h-10 w-10 items-center justify-center rounded-full border border-white/50 backdrop-blur-xs transition hover:bg-white/15 cursor-pointer"
              aria-label="Mẫu trước"
            >
              <ArrowLeft size={16} />
            </button>
            <button
              type="button"
              onClick={() => switchSlide(1)}
              className="flex h-10 w-10 items-center justify-center rounded-full bg-white text-slate-950 shadow-md transition hover:bg-sky-200 cursor-pointer"
              aria-label="Mẫu tiếp theo"
            >
              <ArrowRight size={16} />
            </button>
            <span className="font-code ml-1 text-xs tracking-widest text-slate-200/80">{item.num}</span>
          </div>
        </div>

        {/* Top-Right Swaying Lanyard Promo Card (xl+) */}
        <div className="absolute -top-2 right-6 z-30 hidden xl:block">
          <div className="lanyard-pendulum flex flex-col items-center">
            <div className="h-6 w-4 rounded-b-sm bg-gradient-to-b from-sky-200/80 to-white/95 shadow" />
            <div className="-mt-0.5 h-2 w-3.5 rounded-sm border border-slate-400 bg-slate-300" />
            <button
              type="button"
              onClick={copyLap300}
              className="w-40 rounded-xl border border-white bg-white/95 p-2.5 text-left text-slate-900 shadow-2xl backdrop-blur-xs transition hover:ring-2 hover:ring-sky-400 cursor-pointer"
            >
              <div className="flex items-center justify-between text-[9px] font-bold text-blue-700">
                <span>ƯU ĐÃI CUỐI TUẦN</span>
                <span className="font-code">2026</span>
              </div>
              <div className="font-code mt-1 border-t border-slate-200 pt-1 text-sm font-black text-slate-950">
                LAP300
              </div>
              <div className="text-[11px] font-semibold text-blue-700">Giảm 300.000 đ</div>
              <div className="mt-1.5 flex justify-between border-t border-dotted border-slate-300 pt-1 text-[9.5px]">
                <span className="text-slate-500">ĐƠN ≥ 15TR</span>
                <strong className="text-slate-800">{copied ? 'Đã copy ✓' : 'Copy mã'}</strong>
              </div>
            </button>
          </div>
        </div>

        {/* Bottom-Right Punched Spec Ticket (lg+) */}
        <div className="absolute right-6 bottom-6 z-30 hidden w-64 lg:block">
          <div className="relative rounded-md border border-white/80 bg-white/95 p-4 text-slate-900 shadow-2xl backdrop-blur-xs">
            <span className="absolute top-2 left-2 h-3 w-3 rounded-full bg-[#132940] shadow-inner" />
            <span className="absolute top-2 right-2 h-3 w-3 rounded-full bg-[#132940] shadow-inner" />
            <span className="absolute bottom-2 left-2 h-3 w-3 rounded-full bg-[#132940] shadow-inner" />
            <span className="absolute bottom-2 right-2 h-3 w-3 rounded-full bg-[#132940] shadow-inner" />
            <div className="px-2.5">
              <div className="font-code flex items-center justify-between text-[10px] text-slate-500">
                <span>SPEC TICKET</span>
                <span className="font-bold text-blue-700">{item.brand}</span>
              </div>
              <div className="font-code mt-0.5 text-xl font-black text-slate-950">SKU {item.sku}</div>
              <div className="mt-1.5 space-y-1 text-[11px] font-semibold">
                <div className="flex justify-between border-b border-dotted border-slate-300 py-0.5">
                  <span className="text-slate-500">RAM / SSD</span>
                  <span className="font-code">
                    {item.ram} / {item.ssd}
                  </span>
                </div>
                <div className="flex justify-between border-b border-dotted border-slate-300 py-0.5">
                  <span className="text-slate-500">GIÁ BÁN</span>
                  <span className="font-code tabular-nums font-extrabold text-blue-700">{formatVnd(item.price)}</span>
                </div>
                <div className="flex justify-between py-0.5">
                  <span className="text-slate-500">TÌNH TRẠNG</span>
                  <span className={item.stock <= 0 ? 'font-bold text-rose-600' : item.stock === 1 ? 'font-bold text-amber-700' : 'font-bold text-emerald-700'}>
                    {item.stock <= 0 ? 'Hết hàng' : item.stock === 1 ? 'Còn 1 máy' : `Còn ${item.stock} máy`}
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Scroll hint */}
        <div className="absolute bottom-3 left-1/2 z-30 hidden -translate-x-1/2 flex-col items-center gap-1 text-[10px] font-semibold uppercase tracking-[0.18em] text-slate-200/85 sm:flex">
          <div className="relative h-4 w-[2px] overflow-hidden rounded-full bg-white/30">
            <div className="drip-bead absolute left-0 h-1.5 w-full rounded-full bg-sky-300" />
          </div>
          <span>Cuộn xuống lọc máy</span>
        </div>
      </div>

      {/* Mobile Compact Strip (< md) */}
      <div className="space-y-3 border-t border-slate-800 bg-[#0B172A] p-4 md:hidden">
        <div className="flex items-center justify-between gap-3">
          <div>
            <span className="font-code text-[11px] text-sky-300">
              SKU {item.sku} · {item.ram} / {item.ssd}
            </span>
            <h1 className="text-lg font-extrabold">{item.name}</h1>
          </div>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => switchSlide(-1)}
              className="flex h-8 w-8 items-center justify-center rounded-full border border-white/30 text-xs"
              aria-label="Mẫu trước"
            >
              ←
            </button>
            <button
              type="button"
              onClick={() => switchSlide(1)}
              className="flex h-8 w-8 items-center justify-center rounded-full bg-white text-xs font-bold text-slate-900"
              aria-label="Mẫu tiếp theo"
            >
              →
            </button>
          </div>
        </div>
        <div className="flex items-center justify-between">
          <span className="tabular-nums text-base font-extrabold text-sky-300">{formatVnd(item.price)}</span>
          <Link
            to={`/products/${item.slug}?sku=${item.sku}`}
            className="rounded-lg bg-blue-600 px-3.5 py-1.5 text-xs font-bold text-white"
          >
            Xem cấu hình {item.sku} →
          </Link>
        </div>
      </div>
    </section>
  )
}
