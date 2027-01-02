import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { ToastProvider } from '../../shared/ui'
import {
  DEFAULT_QUICK_QUESTIONS,
  clearAiConversation,
  compareAiProducts,
  fetchAiConfig,
  sendAiChatMessage,
  startNewAiConversation,
} from './api'
import { AiChatWidget } from './components/AiChatWidget'
import { AiComparisonTable } from './components/AiComparisonTable'
import { AiProductCard } from './components/AiProductCard'
import { MarkdownText } from './components/MarkdownText'
import { ZaloConsultButton } from './components/ZaloConsultButton'
import type { ProductComparison, RecommendedProduct } from './types'

const sampleProductA: RecommendedProduct = {
  productId: 1,
  variantId: 102,
  slug: 'dell-a15-gen13',
  sku: 'A15-16',
  name: 'Dell A15 Gen 13',
  brandName: 'Dell',
  categories: ['Lập trình'],
  cpu: 'Intel Core i5 13420H',
  gpu: 'Intel Iris Xe Graphics',
  gpuType: 'INTEGRATED',
  ramGb: 16,
  ssdGb: 512,
  screen: '15.6" FHD IPS',
  weightGrams: 1400,
  color: 'Bạc',
  warrantyMonths: 12,
  listPrice: 16_900_000,
  salePrice: null,
  effectivePrice: 16_900_000,
  discountAmount: 0,
  discountPercent: 0,
  availableQty: 4,
  inStock: true,
  active: true,
  description: 'Laptop lập trình phổ biến.',
  imageUrl: '/images/products/laptop-silver.svg',
  productUrl: '/products/dell-a15-gen13?sku=A15-16&variantId=102',
  matchScore: 90,
  matchReasons: ['RAM 16 GB đáp ứng tốt lập trình và Docker cơ bản.'],
}

const sampleProductB: RecommendedProduct = {
  ...sampleProductA,
  productId: 3,
  variantId: 301,
  slug: 'asus-studio-c16',
  sku: 'C16-16G',
  name: 'ASUS Studio C16 RTX',
  brandName: 'ASUS',
  cpu: 'Intel Core i7 13700H',
  gpu: 'NVIDIA RTX 4060 8GB',
  gpuType: 'DEDICATED',
  ssdGb: 1024,
  screen: '16" QHD+ 165Hz',
  weightGrams: 2100,
  warrantyMonths: 24,
  listPrice: 28_500_000,
  salePrice: 26_900_000,
  effectivePrice: 26_900_000,
  discountAmount: 1_600_000,
  discountPercent: 6,
  availableQty: 0,
  inStock: false,
  productUrl: '/products/asus-studio-c16?sku=C16-16G&variantId=301',
  matchReasons: ['GPU rời RTX 4060 mạnh cho gaming và đồ họa.'],
}

describe('AI Chatbox feature', () => {
  it('provides all 8 required quick questions', () => {
    expect(DEFAULT_QUICK_QUESTIONS).toHaveLength(8)
    expect(DEFAULT_QUICK_QUESTIONS).toContain('Tôi cần laptop để lập trình.')
    expect(DEFAULT_QUICK_QUESTIONS).toContain('Tôi muốn tìm laptop dưới 15 triệu.')
    expect(DEFAULT_QUICK_QUESTIONS).toContain('Tôi muốn so sánh hai mẫu laptop.')
  })

  it('calls backend AI endpoints via httpClient without exposing any Gemini key', async () => {
    const getSpy = vi.spyOn(httpClient, 'get').mockResolvedValueOnce({ data: { enabled: true } } as never)
    const postSpy = vi.spyOn(httpClient, 'post')
      .mockResolvedValueOnce({ data: { sessionId: 's1', message: 'ok' } } as never)
      .mockResolvedValueOnce({ data: { summary: 'cmp' } } as never)
      .mockResolvedValueOnce({ data: { sessionId: 's2' } } as never)
    const delSpy = vi.spyOn(httpClient, 'delete').mockResolvedValueOnce({ data: undefined } as never)

    await fetchAiConfig()
    await sendAiChatMessage({ sessionId: 's1', message: 'Laptop lập trình 20 triệu' })
    await compareAiProducts({ variantIds: [102, 301] })
    await startNewAiConversation('s1')
    await clearAiConversation('s2')

    expect(getSpy).toHaveBeenCalledWith('/ai/config')
    expect(postSpy).toHaveBeenNthCalledWith(
      1,
      '/ai/chat',
      { sessionId: 's1', message: 'Laptop lập trình 20 triệu' },
      { timeout: 35_000 },
    )
    expect(postSpy).toHaveBeenNthCalledWith(
      2,
      '/ai/compare',
      { variantIds: [102, 301] },
      { timeout: 35_000 },
    )
    expect(postSpy).toHaveBeenNthCalledWith(3, '/ai/conversations/new', { previousSessionId: 's1' })
    expect(delSpy).toHaveBeenCalledWith('/ai/conversations/s2')

    getSpy.mockRestore()
    postSpy.mockRestore()
    delSpy.mockRestore()
  })

  it('renders floating AI chat trigger button cleanly', () => {
    const html = renderToStaticMarkup(
      <MemoryRouter>
        <ToastProvider>
          <AiChatWidget />
        </ToastProvider>
      </MemoryRouter>,
    )
    expect(html).toContain('Mở trợ lý AI tư vấn laptop')
    expect(html).toContain('Tư vấn AI')
  })

  it('renders real product card with exact product link, sale price distinction, and stock badge', () => {
    const htmlInStock = renderToStaticMarkup(
      <MemoryRouter>
        <AiProductCard product={sampleProductA} />
      </MemoryRouter>,
    )
    expect(htmlInStock).toContain('Dell A15 Gen 13')
    expect(htmlInStock).toContain('A15-16')
    expect(htmlInStock).toContain('Còn 4')
    expect(htmlInStock).toContain('href="/products/dell-a15-gen13?sku=A15-16&amp;variantId=102"')
    expect(htmlInStock).toContain('Xem chi tiết sản phẩm')

    const htmlDiscountOutOfStock = renderToStaticMarkup(
      <MemoryRouter>
        <AiProductCard product={sampleProductB} />
      </MemoryRouter>,
    )
    expect(htmlDiscountOutOfStock).toContain('Tạm hết hàng')
    expect(htmlDiscountOutOfStock).toContain('-6%')
    expect(htmlDiscountOutOfStock).toContain('26.900.000')
    expect(htmlDiscountOutOfStock).toContain('28.500.000')
  })

  it('renders product comparison table with winner highlights and links', () => {
    const comparison: ProductComparison = {
      title: 'So sánh Dell A15 Gen 13 (A15-16) vs ASUS Studio C16 RTX (C16-16G)',
      products: [sampleProductA, sampleProductB],
      rows: [
        { criterion: 'CPU', values: ['Intel Core i5 13420H', 'Intel Core i7 13700H'], winnerIndex: 1 },
        { criterion: 'GPU', values: ['Intel Iris Xe Graphics', 'NVIDIA RTX 4060 8GB'], winnerIndex: 1 },
      ],
      verdict: 'Chọn **ASUS Studio C16 RTX** cho đồ họa và gaming.',
    }
    const html = renderToStaticMarkup(
      <MemoryRouter>
        <AiComparisonTable comparison={comparison} />
      </MemoryRouter>,
    )
    expect(html).toContain('Intel Core i7 13700H')
    expect(html).toContain('NVIDIA RTX 4060 8GB')
    expect(html).toContain('Xem A15-16')
    expect(html).toContain('Xem C16-16G')
  })

  it('renders Markdown safely and neutralizes javascript URLs', () => {
    const html = renderToStaticMarkup(
      <MemoryRouter>
        <MarkdownText content={'**Đề xuất**: [Xem máy](/products/dell-a15-gen13) và [Click](javascript:alert(1))'} />
      </MemoryRouter>,
    )
    expect(html).toContain('<strong')
    expect(html).toContain('href="/products/dell-a15-gen13"')
    expect(html).not.toContain('javascript:')
  })

  it('renders Zalo consultation button with safe external link or fallback', () => {
    const configured = renderToStaticMarkup(
      <ToastProvider>
        <ZaloConsultButton url="https://zalo.me/0909123456" phone="0909 123 456" />
      </ToastProvider>,
    )
    expect(configured).toContain('href="https://zalo.me/0909123456"')
    expect(configured).toContain('target="_blank"')
    expect(configured).toContain('rel="noopener noreferrer"')
    expect(configured).toContain('Liên hệ nhân viên tư vấn qua Zalo')

    const unconfigured = renderToStaticMarkup(
      <ToastProvider>
        <ZaloConsultButton url={null} />
      </ToastProvider>,
    )
    expect(unconfigured).toContain('<button')
    expect(unconfigured).not.toContain('href=')
  })
})
