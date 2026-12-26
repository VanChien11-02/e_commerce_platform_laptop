import { AppApiError } from '../api/httpClient'
import { matchesDemoPassword, validateNewPassword } from '../auth/password'
import { effectiveVariantPrice, formatSsd } from '../utils/format'
import { getVnNow, isQrWindowOpen } from '../utils/vnClock'
import { createSeedState } from './seedData'
import type {
  BankTransaction,
  CartItem,
  MockDatabaseState,
  Order,
  OrderItem,
  OrderStatus,
  PaymentMethod,
  Product,
  ProductVariant,
  Review,
  SkuInventory,
  StockMovement,
  Supplier,
  User,
  Voucher,
} from './types'

const STORAGE_KEY = 'laptopstore_mock_v1'

export interface CatalogFilter {
  q?: string
  brandId?: number
  categoryId?: number
  cpuId?: number
  gpuId?: number
  gpuType?: 'INTEGRATED' | 'DEDICATED'
  ramGb?: number
  ssdGb?: number
  minPrice?: number
  maxPrice?: number
  sort?: 'price_asc' | 'price_desc'
}

export interface CatalogProductMatch {
  product: Product
  brandName: string
  coverImage: string
  selectedVariant: ProductVariant & {
    price: number
    cpuModel: string
    gpuModel: string
    gpuType: 'INTEGRATED' | 'DEDICATED'
    availableQty: number
  }
  matchedVariantCount: number
}

export interface VoucherPreviewResult {
  valid: boolean
  voucher: Voucher | null
  discountAmount: number
  reason?: string
}

export interface PlaceOrderInput {
  userId: number
  requestKey: string
  paymentMethod: PaymentMethod
  recipientName: string
  recipientPhone: string
  shippingAddress: string
  voucherCode?: string | null
  expectedUnitPrices?: Record<number, number>
}

export interface RecordBankTxInput {
  receivingAccount: string
  bankReference: string
  amount: number
  creditedAt: string
  content: string
  note?: string
}

export interface ImportBatchLine {
  variantId: number
  quantity: number
  unitCost: number
}

type Listener = () => void

function requireValidPassword(value: string) {
  const result = validateNewPassword(value)
  if (result !== true) {
    throw new AppApiError({ status: 400, code: 'VALIDATION_ERROR', message: result })
  }
}

class MockStore {
  private state: MockDatabaseState
  private listeners = new Set<Listener>()

  constructor() {
    this.state = this.loadState()
  }

  private loadState(): MockDatabaseState {
    if (typeof localStorage === 'undefined') {
      return createSeedState()
    }
    try {
      const raw = localStorage.getItem(STORAGE_KEY)
      if (!raw) return createSeedState()
      const parsed = JSON.parse(raw) as MockDatabaseState
      if (!parsed || !Array.isArray(parsed.variants) || !Array.isArray(parsed.orders)) {
        return createSeedState()
      }
      // Preserve old demo state without changing product, voucher or supplier flags.
      parsed.users = parsed.users.map(({ active, ...user }: User & { active?: boolean }) => ({
        ...user,
        deletedAt: user.deletedAt ?? (active === false ? getVnNow().toISOString() : null),
      }))
      return parsed
    } catch {
      return createSeedState()
    }
  }

  private persist(): void {
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(this.state))
    }
    this.listeners.forEach(fn => fn())
  }

  private nextId(key: string): number {
    const id = this.state.nextIds[key] ?? 1
    this.state.nextIds[key] = id + 1
    return id
  }

  subscribe(listener: Listener): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  getState(): MockDatabaseState {
    return this.state
  }

  reset(): void {
    this.state = createSeedState()
    this.persist()
  }

  private findUserOrThrow(userId: number): User {
    const user = this.state.users.find(u => u.id === userId)
    if (!user) {
      throw new AppApiError({ status: 404, code: 'USER_NOT_FOUND', message: 'Không tìm thấy tài khoản.' })
    }
    return user
  }

  private requireAdmin(actorId: number): User {
    const user = this.findUserOrThrow(actorId)
    if (user.role !== 'ADMIN' || user.deletedAt) {
      throw new AppApiError({ status: 403, code: 'FORBIDDEN', message: 'Chỉ quản trị viên mới được thực hiện thao tác này.' })
    }
    return user
  }

  // ---------- Auth & User ----------

  login(email: string, password: string): User {
    const norm = email.trim().toLowerCase()
    const user = this.state.users.find(u => u.email.toLowerCase() === norm)
    if (!user || user.deletedAt || !matchesDemoPassword(password, user.password)) {
      throw new AppApiError({ status: 401, code: 'INVALID_CREDENTIALS', message: 'Email hoặc mật khẩu không chính xác.' })
    }
    return user
  }

  register(input: { email: string; password: string; fullName: string; phone: string; address?: string }): User {
    requireValidPassword(input.password)
    const norm = input.email.trim().toLowerCase()
    if (this.state.users.some(u => u.email.toLowerCase() === norm)) {
      throw new AppApiError({ status: 409, code: 'EMAIL_EXISTS', message: 'Email này đã được đăng ký.' })
    }
    const user: User = {
      id: this.nextId('user'),
      email: norm,
      fullName: input.fullName.trim(),
      phone: input.phone.trim(),
      address: (input.address ?? '').trim(),
      role: 'CUSTOMER',
      deletedAt: null,
      password: input.password.trim(),
      createdAt: getVnNow().toISOString(),
    }
    this.state.users.push(user)
    this.persist()
    return user
  }

  updateProfile(userId: number, patch: { fullName: string; phone: string; address: string }): User {
    const user = this.findUserOrThrow(userId)
    user.fullName = patch.fullName.trim()
    user.phone = patch.phone.trim()
    user.address = patch.address.trim()
    this.persist()
    return user
  }

  changePassword(userId: number, currentPassword: string, newPassword: string): void {
    const user = this.findUserOrThrow(userId)
    if (!matchesDemoPassword(currentPassword, user.password)) {
      const message = 'Mật khẩu hiện tại không đúng.'
      throw new AppApiError({
        status: 400, code: 'WRONG_PASSWORD', message, fieldErrors: { currentPassword: message },
      })
    }
    requireValidPassword(newPassword)
    const trimmed = newPassword.trim()
    if (trimmed === user.password) {
      const message = 'Mật khẩu mới phải khác mật khẩu hiện tại.'
      throw new AppApiError({
        status: 400, code: 'PASSWORD_SAME_AS_CURRENT', message, fieldErrors: { newPassword: message },
      })
    }
    user.password = trimmed
    this.persist()
  }

  setUserDeleted(adminId: number, targetUserId: number, deleted: boolean): void {
    this.requireAdmin(adminId)
    const target = this.findUserOrThrow(targetUserId)
    if (target.role !== 'CUSTOMER') {
      throw new AppApiError({ status: 403, code: 'ADMIN_ACTION_FORBIDDEN', message: 'Chỉ được thay đổi trạng thái khách hàng.' })
    }
    target.deletedAt = deleted ? target.deletedAt ?? getVnNow().toISOString() : null
    this.persist()
  }

  // ---------- Inventory View (`sku_inventory`) ----------

  getSkuInventory(variantId: number, now: Date = getVnNow()): SkuInventory {
    const variant = this.state.variants.find(v => v.id === variantId)
    if (!variant) {
      throw new AppApiError({ status: 404, code: 'VARIANT_NOT_FOUND', message: 'Không tìm thấy mã SKU.' })
    }
    const onHand = this.state.stockMovements
      .filter(m => m.variantId === variantId)
      .reduce((sum, m) => sum + m.delta, 0)

    let temporaryQty = 0
    let confirmedQty = 0

    for (const order of this.state.orders) {
      const line = order.items.find(i => i.variantId === variantId)
      if (!line) continue
      if (
        order.paymentMethod === 'QR' &&
        order.status === 'PENDING' &&
        order.holdUntil &&
        now.getTime() < new Date(order.holdUntil).getTime()
      ) {
        temporaryQty += line.quantity
      } else if (order.status === 'CONFIRMED') {
        confirmedQty += line.quantity
      }
    }

    const availableQty = Math.max(0, onHand - temporaryQty - confirmedQty)
    return {
      variantId,
      sku: variant.sku,
      onHand,
      temporaryQty,
      confirmedQty,
      availableQty,
    }
  }

  getAllSkuInventory(now: Date = getVnNow()): SkuInventory[] {
    return this.state.variants.map(v => this.getSkuInventory(v.id, now))
  }

  getHoldingOrdersForVariant(variantId: number, now: Date = getVnNow()): Order[] {
    return this.state.orders.filter(order => {
      if (!order.items.some(i => i.variantId === variantId)) return false
      if (order.status === 'CONFIRMED') return true
      return (
        order.paymentMethod === 'QR' &&
        order.status === 'PENDING' &&
        Boolean(order.holdUntil && now.getTime() < new Date(order.holdUntil).getTime())
      )
    })
  }

  // ---------- Catalog ----------

  formatVariantConfig(variant: ProductVariant): string {
    const cpu = this.state.cpus.find(c => c.id === variant.cpuId)?.model ?? 'CPU'
    const gpu = this.state.gpus.find(g => g.id === variant.gpuId)?.model ?? 'GPU'
    return `${cpu} · ${variant.ramGb} GB RAM · ${formatSsd(variant.ssdGb)} SSD · ${gpu} · ${variant.color}`
  }

  getProductCoverImage(productId: number): string {
    const imgs = this.state.productImages
      .filter(i => i.productId === productId)
      .sort((a, b) => a.position - b.position)
    return imgs[0]?.url ?? '/images/products/laptop-silver.svg'
  }

  filterCatalogProducts(filter: CatalogFilter = {}, now: Date = getVnNow()): CatalogProductMatch[] {
    const query = filter.q?.trim().toLowerCase() ?? ''
    const matches: CatalogProductMatch[] = []

    for (const product of this.state.products) {
      if (!product.active) continue
      if (filter.brandId && product.brandId !== filter.brandId) continue
      if (filter.categoryId && !product.categoryIds.includes(filter.categoryId)) continue

      const brandName = this.state.brands.find(b => b.id === product.brandId)?.name ?? ''

      const matchingVariants = this.state.variants
        .filter(v => v.productId === product.id && v.active)
        .map(v => {
          const cpu = this.state.cpus.find(c => c.id === v.cpuId)
          const gpu = this.state.gpus.find(g => g.id === v.gpuId)
          const inv = this.getSkuInventory(v.id, now)
          const price = effectiveVariantPrice(v.listPrice, v.salePrice)
          return {
            ...v,
            price,
            cpuModel: cpu?.model ?? '',
            gpuModel: gpu?.model ?? '',
            gpuType: gpu?.type ?? ('INTEGRATED' as const),
            availableQty: inv.availableQty,
          }
        })
        .filter(v => {
          if (v.availableQty <= 0) return false
          if (filter.cpuId && v.cpuId !== filter.cpuId) return false
          if (filter.gpuId && v.gpuId !== filter.gpuId) return false
          if (filter.gpuType && v.gpuType !== filter.gpuType) return false
          if (filter.ramGb && v.ramGb !== filter.ramGb) return false
          if (filter.ssdGb && v.ssdGb !== filter.ssdGb) return false
          if (filter.minPrice !== undefined && v.price < filter.minPrice) return false
          if (filter.maxPrice !== undefined && v.price >= filter.maxPrice) return false
          if (query) {
            const haystack = `${product.name} ${brandName} ${v.sku} ${v.cpuModel} ${v.gpuModel} ${v.ramGb}gb ${formatSsd(v.ssdGb)}`.toLowerCase()
            if (!haystack.includes(query)) return false
          }
          return true
        })
        .sort((a, b) => a.price - b.price || a.id - b.id)

      if (matchingVariants.length > 0) {
        matches.push({
          product,
          brandName,
          coverImage: this.getProductCoverImage(product.id),
          selectedVariant: matchingVariants[0],
          matchedVariantCount: matchingVariants.length,
        })
      }
    }

    matches.sort((a, b) => {
      if (filter.sort === 'price_desc') {
        return b.selectedVariant.price - a.selectedVariant.price || a.product.id - b.product.id
      }
      return a.selectedVariant.price - b.selectedVariant.price || a.product.id - b.product.id
    })

    return matches
  }

  getProductBySlug(slug: string, now: Date = getVnNow()) {
    const product = this.state.products.find(p => p.slug === slug)
    if (!product) return null
    const brand = this.state.brands.find(b => b.id === product.brandId)!
    const categories = this.state.categories.filter(c => product.categoryIds.includes(c.id))
    const images = this.state.productImages
      .filter(i => i.productId === product.id)
      .sort((a, b) => a.position - b.position)
    const variants = this.state.variants
      .filter(v => v.productId === product.id)
      .map(v => {
        const cpu = this.state.cpus.find(c => c.id === v.cpuId)
        const gpu = this.state.gpus.find(g => g.id === v.gpuId)
        const inv = this.getSkuInventory(v.id, now)
        return {
          ...v,
          price: effectiveVariantPrice(v.listPrice, v.salePrice),
          cpuModel: cpu?.model ?? '',
          gpuModel: gpu?.model ?? '',
          gpuType: gpu?.type ?? ('INTEGRATED' as const),
          inventory: inv,
        }
      })
    return { product, brand, categories, images, variants }
  }

  upsertProduct(
    input: Omit<Product, 'id'> & { id?: number; coverImageUrl?: string },
  ): Product {
    if (input.categoryIds.length === 0) {
      throw new AppApiError({ status: 400, code: 'CATEGORY_REQUIRED', message: 'Mẫu laptop cần ít nhất một danh mục.' })
    }
    const slug = input.slug.trim().toLowerCase()
    const duplicateSlug = this.state.products.find(p => p.slug === slug && p.id !== input.id)
    if (duplicateSlug) {
      throw new AppApiError({ status: 409, code: 'SLUG_EXISTS', message: 'Đường dẫn (slug) mẫu laptop đã tồn tại.' })
    }

    let product: Product
    if (input.id) {
      const existing = this.state.products.find(p => p.id === input.id)
      if (!existing) throw new AppApiError({ status: 404, code: 'PRODUCT_NOT_FOUND', message: 'Không tìm thấy mẫu laptop.' })
      Object.assign(existing, { ...input, slug })
      product = existing
    } else {
      product = {
        id: this.nextId('product'),
        brandId: input.brandId,
        categoryIds: [...input.categoryIds],
        slug,
        name: input.name.trim(),
        generation: input.generation.trim(),
        screen: input.screen.trim(),
        weightKg: input.weightKg,
        description: input.description.trim(),
        highlights: input.highlights.trim(),
        limitations: input.limitations.trim(),
        active: input.active,
      }
      this.state.products.push(product)
    }

    if (input.coverImageUrl?.trim()) {
      const existingCover = this.state.productImages.find(i => i.productId === product.id && i.position === 0)
      if (existingCover) {
        existingCover.url = input.coverImageUrl.trim()
      } else {
        this.state.productImages.push({
          id: this.nextId('productImage'),
          productId: product.id,
          url: input.coverImageUrl.trim(),
          position: 0,
        })
      }
    }

    this.persist()
    return product
  }

  upsertVariant(input: Omit<ProductVariant, 'id'> & { id?: number }): ProductVariant {
    const sku = input.sku.trim().toUpperCase()
    if (!sku) throw new AppApiError({ status: 400, code: 'SKU_REQUIRED', message: 'Mã SKU không được để trống.' })
    if (input.listPrice <= 0) throw new AppApiError({ status: 400, code: 'INVALID_PRICE', message: 'Giá bán phải là số dương.' })

    const dupSku = this.state.variants.find(v => v.sku.toUpperCase() === sku && v.id !== input.id)
    if (dupSku) {
      throw new AppApiError({ status: 409, code: 'SKU_EXISTS', message: `Mã SKU ${sku} đã tồn tại trong cửa hàng.` })
    }
    const dupCombo = this.state.variants.find(
      v =>
        v.productId === input.productId &&
        v.cpuId === input.cpuId &&
        v.ramGb === input.ramGb &&
        v.ssdGb === input.ssdGb &&
        v.gpuId === input.gpuId &&
        v.color.trim().toLowerCase() === input.color.trim().toLowerCase() &&
        v.id !== input.id,
    )
    if (dupCombo) {
      throw new AppApiError({
        status: 409,
        code: 'VARIANT_COMBO_EXISTS',
        message: 'Tổ hợp cấu hình CPU/RAM/SSD/GPU/Màu này đã tồn tại trong cùng mẫu máy.',
      })
    }

    if (input.id) {
      const existing = this.state.variants.find(v => v.id === input.id)
      if (!existing) throw new AppApiError({ status: 404, code: 'VARIANT_NOT_FOUND', message: 'Không tìm thấy cấu hình.' })
      Object.assign(existing, { ...input, sku })
      this.persist()
      return existing
    }

    const created: ProductVariant = {
      ...input,
      id: this.nextId('variant'),
      sku,
    }
    this.state.variants.push(created)
    this.persist()
    return created
  }

  toggleVariantActive(variantId: number): ProductVariant {
    const v = this.state.variants.find(item => item.id === variantId)
    if (!v) throw new AppApiError({ status: 404, code: 'VARIANT_NOT_FOUND', message: 'Không tìm thấy SKU.' })
    v.active = !v.active
    this.persist()
    return v
  }

  // ---------- Cart ----------

  getCart(userId: number, now: Date = getVnNow()) {
    return this.state.cartItems
      .filter(ci => ci.userId === userId)
      .map(ci => {
        const variant = this.state.variants.find(v => v.id === ci.variantId)!
        const product = this.state.products.find(p => p.id === variant.productId)!
        const inv = this.getSkuInventory(variant.id, now)
        const unitPrice = effectiveVariantPrice(variant.listPrice, variant.salePrice)
        return {
          ...ci,
          variant,
          product,
          coverImage: this.getProductCoverImage(product.id),
          configuration: this.formatVariantConfig(variant),
          unitPrice,
          lineTotal: unitPrice * ci.quantity,
          availableQty: inv.availableQty,
        }
      })
  }

  addToCart(userId: number, variantId: number, quantity = 1): CartItem {
    this.findUserOrThrow(userId)
    if (quantity <= 0) throw new AppApiError({ status: 400, code: 'INVALID_QTY', message: 'Số lượng phải lớn hơn 0.' })
    const variant = this.state.variants.find(v => v.id === variantId)
    if (!variant || !variant.active) {
      throw new AppApiError({ status: 400, code: 'VARIANT_INACTIVE', message: 'Phiên bản này hiện đã ngừng kinh doanh.' })
    }
    const inv = this.getSkuInventory(variantId)
    if (inv.availableQty <= 0) {
      throw new AppApiError({ status: 400, code: 'OUT_OF_STOCK', message: `Cấu hình ${variant.sku} hiện tạm hết hàng.` })
    }
    const existing = this.state.cartItems.find(ci => ci.userId === userId && ci.variantId === variantId)
    const nextQty = (existing?.quantity ?? 0) + quantity
    if (nextQty > inv.availableQty) {
      throw new AppApiError({
        status: 400,
        code: 'EXCEEDS_STOCK',
        message: `Cấu hình ${variant.sku} chỉ còn ${inv.availableQty} chiếc có thể bán.`,
      })
    }
    if (existing) {
      existing.quantity = nextQty
      this.persist()
      return existing
    }
    const item: CartItem = {
      id: this.nextId('cartItem'),
      userId,
      variantId,
      quantity,
    }
    this.state.cartItems.push(item)
    this.persist()
    return item
  }

  updateCartQty(userId: number, cartItemId: number, quantity: number): void {
    const idx = this.state.cartItems.findIndex(ci => ci.id === cartItemId && ci.userId === userId)
    if (idx === -1) return
    if (quantity <= 0) {
      this.state.cartItems.splice(idx, 1)
      this.persist()
      return
    }
    const item = this.state.cartItems[idx]
    const inv = this.getSkuInventory(item.variantId)
    if (quantity > inv.availableQty) {
      throw new AppApiError({
        status: 400,
        code: 'EXCEEDS_STOCK',
        message: `Chỉ còn ${inv.availableQty} chiếc ${inv.sku} có thể bán.`,
      })
    }
    item.quantity = quantity
    this.persist()
  }

  removeCartItem(userId: number, cartItemId: number): void {
    this.state.cartItems = this.state.cartItems.filter(ci => !(ci.id === cartItemId && ci.userId === userId))
    this.persist()
  }

  // ---------- Voucher ----------

  countVoucherUsage(voucherId: number, userId?: number, now: Date = getVnNow()): number {
    return this.state.orders.filter(order => {
      if (order.voucherId !== voucherId) return false
      if (userId !== undefined && order.userId !== userId) return false
      if (order.status === 'CANCELLED' || order.status === 'RETURNED') return false
      // Expired QR pending orders release voucher usage
      if (
        order.paymentMethod === 'QR' &&
        order.status === 'PENDING' &&
        order.holdUntil &&
        now.getTime() >= new Date(order.holdUntil).getTime()
      ) {
        return false
      }
      return true
    }).length
  }

  previewVoucher(code: string, userId: number, subtotal: number, now: Date = getVnNow()): VoucherPreviewResult {
    const norm = code.trim().toUpperCase()
    if (!norm) return { valid: false, voucher: null, discountAmount: 0, reason: 'Vui lòng nhập mã ưu đãi.' }
    const voucher = this.state.vouchers.find(v => v.code.toUpperCase() === norm)
    if (!voucher) return { valid: false, voucher: null, discountAmount: 0, reason: `Không tìm thấy mã ưu đãi "${norm}".` }
    if (!voucher.active) return { valid: false, voucher, discountAmount: 0, reason: 'Mã ưu đãi hiện đã tạm ngưng.' }
    if (now.getTime() < new Date(voucher.startsAt).getTime() || now.getTime() >= new Date(voucher.endsAt).getTime()) {
      return { valid: false, voucher, discountAmount: 0, reason: 'Mã ưu đãi chưa đến hạn hoặc đã hết thời gian áp dụng.' }
    }
    if (subtotal < voucher.minOrderSubtotal) {
      return {
        valid: false,
        voucher,
        discountAmount: 0,
        reason: `Đơn hàng chưa đạt mức tối thiểu ${voucher.minOrderSubtotal.toLocaleString('vi-VN')} đ để dùng mã ${voucher.code}.`,
      }
    }
    if (voucher.usageLimit !== null && this.countVoucherUsage(voucher.id, undefined, now) >= voucher.usageLimit) {
      return { valid: false, voucher, discountAmount: 0, reason: `Mã ${voucher.code} đã hết lượt sử dụng toàn chương trình.` }
    }
    if (voucher.usageLimitPerUser !== null && this.countVoucherUsage(voucher.id, userId, now) >= voucher.usageLimitPerUser) {
      return { valid: false, voucher, discountAmount: 0, reason: `Tài khoản của bạn đã dùng hết lượt cho mã ${voucher.code}.` }
    }

    let discountAmount =
      voucher.discountType === 'FIXED'
        ? voucher.discountValue
        : Math.floor((subtotal * voucher.discountValue) / 100)
    if (voucher.discountType === 'PERCENTAGE' && voucher.maxDiscount !== null) {
      discountAmount = Math.min(discountAmount, voucher.maxDiscount)
    }
    if (discountAmount <= 0 || discountAmount >= subtotal) {
      return { valid: false, voucher, discountAmount: 0, reason: 'Mức giảm không hợp lệ cho giá trị đơn hàng này.' }
    }
    return { valid: true, voucher, discountAmount }
  }

  upsertVoucher(adminId: number, input: Omit<Voucher, 'id'> & { id?: number }): Voucher {
    this.requireAdmin(adminId)
    const code = input.code.trim().toUpperCase()
    const dup = this.state.vouchers.find(v => v.code.toUpperCase() === code && v.id !== input.id)
    if (dup) throw new AppApiError({ status: 409, code: 'VOUCHER_EXISTS', message: `Mã ${code} đã tồn tại.` })

    if (input.id) {
      const existing = this.state.vouchers.find(v => v.id === input.id)
      if (!existing) throw new AppApiError({ status: 404, code: 'VOUCHER_NOT_FOUND', message: 'Không tìm thấy mã ưu đãi.' })
      Object.assign(existing, { ...input, code })
      this.persist()
      return existing
    }
    const created: Voucher = { ...input, id: this.nextId('voucher'), code }
    this.state.vouchers.push(created)
    this.persist()
    return created
  }

  toggleVoucherActive(adminId: number, voucherId: number): Voucher {
    this.requireAdmin(adminId)
    const v = this.state.vouchers.find(item => item.id === voucherId)
    if (!v) throw new AppApiError({ status: 404, code: 'VOUCHER_NOT_FOUND', message: 'Không tìm thấy voucher.' })
    v.active = !v.active
    this.persist()
    return v
  }

  // ---------- Orders & Payment QR ----------

  private flagOrderTransactionsForRefund(orderId: number, noteSuffix: string): void {
    for (const tx of this.state.bankTransactions) {
      if (tx.orderId === orderId && tx.status === 'VERIFIED' && tx.refundStatus === 'NONE') {
        tx.refundStatus = 'PENDING'
        tx.refundAmount = tx.amount
        tx.note = `${tx.note ? tx.note + ' · ' : ''}${noteSuffix}`
      }
    }
  }

  expireOverdueQrOrders(now: Date = getVnNow()): number {
    let count = 0
    for (const order of this.state.orders) {
      if (
        order.paymentMethod === 'QR' &&
        order.status === 'PENDING' &&
        order.holdUntil &&
        now.getTime() >= new Date(order.holdUntil).getTime()
      ) {
        order.status = 'CANCELLED'
        order.paymentStatus = 'EXPIRED'
        order.cancelReason = 'Hết thời hạn giữ hàng 30 phút chưa hoàn tất đối chiếu QR'
        this.flagOrderTransactionsForRefund(order.id, `Chờ hoàn do đơn ${order.orderCode} hết hạn giữ QR`)
        order.history.push({
          id: this.nextId('history'),
          orderId: order.id,
          fromStatus: 'PENDING',
          toStatus: 'CANCELLED',
          actorId: null,
          actorName: 'Hệ thống tự động',
          note: 'Hết hạn giữ hàng QR (30 phút), giải phóng tồn khả dụng.',
          createdAt: now.toISOString(),
        })
        count++
      }
    }
    if (count > 0) this.persist()
    return count
  }

  placeOrder(input: PlaceOrderInput): Order {
    const user = this.findUserOrThrow(input.userId)
    const now = getVnNow()

    // 1. Check idempotency BEFORE checking QR window or cart
    const existingByKey = this.state.orders.find(
      o => o.userId === input.userId && o.requestKey === input.requestKey,
    )
    if (existingByKey) {
      return existingByKey
    }

    const cartLines = this.getCart(input.userId, now)
    if (cartLines.length === 0) {
      throw new AppApiError({ status: 400, code: 'EMPTY_CART', message: 'Giỏ hàng đang trống.' })
    }

    // Check price changes if client sent expected prices
    if (input.expectedUnitPrices) {
      const changed = cartLines.filter(
        line =>
          input.expectedUnitPrices![line.variantId] !== undefined &&
          input.expectedUnitPrices![line.variantId] !== line.unitPrice,
      )
      if (changed.length > 0) {
        throw new AppApiError({
          status: 409,
          code: 'PRICE_CHANGED',
          message: `Giá sản phẩm ${changed.map(c => c.variant.sku).join(', ')} vừa thay đổi. Vui lòng kiểm tra và xác nhận lại tổng tiền.`,
        })
      }
    }

    // Validate stock & active for all lines
    for (const line of cartLines) {
      if (!line.variant.active || !line.product.active) {
        throw new AppApiError({ status: 400, code: 'VARIANT_INACTIVE', message: `SKU ${line.variant.sku} đã ngừng bán.` })
      }
      if (line.availableQty < line.quantity) {
        throw new AppApiError({
          status: 409,
          code: 'STOCK_UNAVAILABLE',
          message: `SKU ${line.variant.sku} không đủ tồn khả dụng (còn ${line.availableQty}, cần ${line.quantity}).`,
        })
      }
    }

    // Close overdue pending QR orders of this user before enforcing 1 pending QR rule
    this.expireOverdueQrOrders(now)

    if (input.paymentMethod === 'QR') {
      if (!isQrWindowOpen(now)) {
        throw new AppApiError({
          status: 400,
          code: 'QR_OUT_OF_HOURS',
          message: 'Cửa hàng nhận đơn chuyển khoản từ 08:00 đến trước 20:30. Bạn có thể chọn COD hoặc quay lại sau.',
        })
      }
      const existingPendingQr = this.state.orders.find(
        o => o.userId === input.userId && o.paymentMethod === 'QR' && o.status === 'PENDING',
      )
      if (existingPendingQr) {
        throw new AppApiError({
          status: 409,
          code: 'PENDING_QR_EXISTS',
          message: `Bạn đang có đơn QR chờ xử lý (${existingPendingQr.orderCode}). Mỗi tài khoản chỉ giữ tối đa một đơn QR đang chờ.`,
        })
      }
    }

    const subtotal = cartLines.reduce((sum, l) => sum + l.lineTotal, 0)
    let voucherId: number | null = null
    let voucherCode: string | null = null
    let discountAmount = 0

    if (input.voucherCode?.trim()) {
      const preview = this.previewVoucher(input.voucherCode, input.userId, subtotal, now)
      if (!preview.valid || !preview.voucher) {
        throw new AppApiError({ status: 400, code: 'VOUCHER_INVALID', message: preview.reason ?? 'Mã ưu đãi không hợp lệ.' })
      }
      voucherId = preview.voucher.id
      voucherCode = preview.voucher.code
      discountAmount = preview.discountAmount
    }

    const orderId = this.nextId('order')
    const orderCode = `DH${orderId}`
    const shippingFee = 0
    const totalDue = subtotal - discountAmount + shippingFee

    const payBy =
      input.paymentMethod === 'QR' ? new Date(now.getTime() + 15 * 60 * 1000).toISOString() : null
    const holdUntil =
      input.paymentMethod === 'QR' ? new Date(now.getTime() + 30 * 60 * 1000).toISOString() : null

    const items: OrderItem[] = cartLines.map(line => ({
      id: this.nextId('orderItem'),
      orderId,
      variantId: line.variantId,
      productId: line.product.id,
      sku: line.variant.sku,
      productName: line.product.name,
      configuration: line.configuration,
      unitPrice: line.unitPrice,
      quantity: line.quantity,
      lineTotal: line.lineTotal,
      warrantyMonths: line.variant.warrantyMonths,
    }))

    const order: Order = {
      id: orderId,
      orderCode,
      userId: input.userId,
      requestKey: input.requestKey,
      recipientName: input.recipientName.trim(),
      recipientPhone: input.recipientPhone.trim(),
      shippingAddress: input.shippingAddress.trim(),
      paymentMethod: input.paymentMethod,
      status: 'PENDING',
      paymentStatus: 'UNPAID',
      voucherId,
      voucherCode,
      subtotal,
      discountAmount,
      shippingFee,
      totalDue,
      transferCode: input.paymentMethod === 'QR' ? `LT${orderId}` : null,
      payBy,
      holdUntil,
      reportedAt: null,
      shippingTrackingCode: null,
      cancelReason: null,
      failureReason: null,
      deliveredAt: null,
      createdAt: now.toISOString(),
      items,
      history: [
        {
          id: this.nextId('history'),
          orderId,
          fromStatus: null,
          toStatus: 'PENDING',
          actorId: user.id,
          actorName: user.fullName,
          note:
            input.paymentMethod === 'QR'
              ? `Tạo đơn QR (mã LT${orderId}), giữ tạm đủ hàng trong 30 phút.`
              : 'Đã nhận đơn COD. Cửa hàng sẽ kiểm tra và xác nhận còn hàng.',
          createdAt: now.toISOString(),
        },
      ],
    }

    this.state.orders.unshift(order)
    // Clear purchased lines from cart only after order succeeds
    this.state.cartItems = this.state.cartItems.filter(ci => ci.userId !== input.userId)
    this.persist()
    return order
  }

  listOrders(actorId: number): Order[] {
    const actor = this.findUserOrThrow(actorId)
    if (actor.role === 'ADMIN') return [...this.state.orders]
    return this.state.orders.filter(o => o.userId === actor.id)
  }

  getOrderById(orderId: number, actorId: number): Order {
    const actor = this.findUserOrThrow(actorId)
    const order = this.state.orders.find(o => o.id === orderId)
    if (!order) {
      throw new AppApiError({ status: 404, code: 'ORDER_NOT_FOUND', message: 'Không tìm thấy đơn hàng.' })
    }
    if (actor.role !== 'ADMIN' && order.userId !== actor.id) {
      throw new AppApiError({ status: 403, code: 'FORBIDDEN', message: 'Bạn không có quyền truy cập đơn hàng này.' })
    }
    return order
  }

  private pushHistory(order: Order, fromStatus: OrderStatus, toStatus: OrderStatus, actor: User, note: string, now: Date) {
    order.history.push({
      id: this.nextId('history'),
      orderId: order.id,
      fromStatus,
      toStatus,
      actorId: actor.id,
      actorName: actor.fullName,
      note,
      createdAt: now.toISOString(),
    })
  }

  confirmCodOrder(orderId: number, adminId: number): Order {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    this.expireOverdueQrOrders(now)

    const order = this.getOrderById(orderId, adminId)
    if (order.paymentMethod !== 'COD' || order.status !== 'PENDING') {
      throw new AppApiError({ status: 400, code: 'INVALID_TRANSITION', message: 'Chỉ xác nhận trực tiếp đơn COD đang ở trạng thái Chờ xác nhận.' })
    }

    // All-or-nothing SKU availability check
    const lacking: string[] = []
    for (const line of order.items) {
      const inv = this.getSkuInventory(line.variantId, now)
      if (inv.availableQty < line.quantity) {
        lacking.push(`${line.sku} (cần ${line.quantity}, còn bán ${inv.availableQty})`)
      }
    }
    if (lacking.length > 0) {
      throw new AppApiError({
        status: 409,
        code: 'STOCK_UNAVAILABLE',
        message: `STOCK_UNAVAILABLE: Không đủ tồn khả dụng cho ${lacking.join(', ')}. Toàn bộ đơn chưa bị giữ hàng.`,
      })
    }

    order.status = 'CONFIRMED'
    this.pushHistory(order, 'PENDING', 'CONFIRMED', admin, 'Xác nhận đơn COD và giữ trọn số lượng theo SKU.', now)
    this.persist()
    return order
  }

  cancelOrder(orderId: number, actorId: number, reason: string): Order {
    const actor = this.findUserOrThrow(actorId)
    const now = getVnNow()
    const order = this.getOrderById(orderId, actorId)

    if (order.status !== 'PENDING' && order.status !== 'CONFIRMED') {
      throw new AppApiError({ status: 400, code: 'CANNOT_CANCEL', message: 'Không thể hủy đơn ở trạng thái hiện tại.' })
    }
    if (actor.role !== 'ADMIN') {
      if (order.status !== 'PENDING') {
        throw new AppApiError({ status: 403, code: 'FORBIDDEN', message: 'Đơn đã xác nhận, vui lòng liên hệ cửa hàng để hủy.' })
      }
      if (order.paymentMethod === 'QR') {
        if (order.reportedAt) {
          throw new AppApiError({ status: 400, code: 'QR_REPORTED', message: 'Bạn đã báo chuyển khoản, yêu cầu hủy cần đi qua cửa hàng.' })
        }
        if (order.payBy && now.getTime() >= new Date(order.payBy).getTime()) {
          throw new AppApiError({ status: 400, code: 'QR_PAYBY_PASSED', message: 'Đã quá hạn chuyển khoản, vui lòng chờ cửa hàng đối chiếu.' })
        }
      }
    }

    const prev = order.status
    order.status = 'CANCELLED'
    order.cancelReason = reason.trim() || 'Hủy theo yêu cầu'
    if (order.paymentMethod === 'QR') {
      this.flagOrderTransactionsForRefund(order.id, `Chờ hoàn tiền do hủy đơn ${order.orderCode} trước giao`)
    }

    this.pushHistory(
      order,
      prev,
      'CANCELLED',
      actor,
      `Hủy đơn: ${order.cancelReason}.${prev === 'CONFIRMED' || order.paymentMethod === 'QR' ? ' Đã nhả lượng giữ đúng một lần.' : ''}`,
      now,
    )
    this.persist()
    return order
  }

  shipOrder(orderId: number, adminId: number, trackingCode?: string): Order {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const order = this.getOrderById(orderId, adminId)
    if (order.status !== 'CONFIRMED') {
      throw new AppApiError({ status: 400, code: 'INVALID_TRANSITION', message: 'Chỉ bàn giao đơn ở trạng thái Đã xác nhận.' })
    }
    if (order.paymentMethod === 'QR' && order.paymentStatus !== 'PAID') {
      throw new AppApiError({ status: 400, code: 'QR_UNPAID', message: 'Không thể bàn giao đơn QR chưa đối chiếu đủ tiền.' })
    }

    for (const line of order.items) {
      const movement: StockMovement = {
        id: this.nextId('movement'),
        variantId: line.variantId,
        sku: line.sku,
        supplierId: null,
        referenceCode: null,
        unitCost: null,
        orderId: order.id,
        kind: 'EXPORT',
        delta: -line.quantity,
        damagedQty: 0,
        reason: `Xuất kho bàn giao đơn ${order.orderCode}`,
        actorId: admin.id,
        actorName: admin.fullName,
        createdAt: now.toISOString(),
      }
      this.state.stockMovements.unshift(movement)
    }

    order.status = 'SHIPPING'
    order.shippingTrackingCode = trackingCode?.trim() || `VN-${order.orderCode}`
    const codNote = order.paymentMethod === 'QR' ? 'Thu hộ COD: 0 đ (đã thanh toán QR).' : `Thu hộ COD: ${order.totalDue.toLocaleString('vi-VN')} đ.`
    this.pushHistory(order, 'CONFIRMED', 'SHIPPING', admin, `Bàn giao vận chuyển (${order.shippingTrackingCode}). ${codNote}`, now)
    this.persist()
    return order
  }

  deliverOrder(orderId: number, adminId: number): Order {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const order = this.getOrderById(orderId, adminId)
    if (order.status !== 'SHIPPING') {
      throw new AppApiError({ status: 400, code: 'INVALID_TRANSITION', message: 'Chỉ xác nhận giao thành công cho đơn Đang giao.' })
    }
    order.status = 'DELIVERED'
    order.deliveredAt = now.toISOString()
    if (order.paymentMethod === 'COD') {
      order.paymentStatus = 'PAID'
    }
    this.pushHistory(
      order,
      'SHIPPING',
      'DELIVERED',
      admin,
      order.paymentMethod === 'COD'
        ? `Giao thành công, thu COD ${order.totalDue.toLocaleString('vi-VN')} đ và kích hoạt bảo hành.`
        : 'Giao thành công (thu hộ 0 đ) và kích hoạt bảo hành.',
      now,
    )
    this.persist()
    return order
  }

  markOrderReturning(orderId: number, adminId: number, reason: string): Order {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const order = this.getOrderById(orderId, adminId)
    if (order.status !== 'SHIPPING') {
      throw new AppApiError({ status: 400, code: 'INVALID_TRANSITION', message: 'Chỉ chuyển Chờ hàng về từ trạng thái Đang giao.' })
    }
    order.status = 'RETURNING'
    order.failureReason = reason.trim() || 'Khách từ chối nhận hàng'
    this.pushHistory(order, 'SHIPPING', 'RETURNING', admin, `Giao thất bại: ${order.failureReason}. Chờ nhận lại hàng kiểm tra.`, now)
    this.persist()
    return order
  }

  completeOrderReturn(
    orderId: number,
    adminId: number,
    lines: Array<{ variantId: number; goodQty: number; damagedQty: number; note?: string }>,
  ): Order {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const order = this.getOrderById(orderId, adminId)
    if (order.status !== 'RETURNING') {
      throw new AppApiError({ status: 400, code: 'INVALID_TRANSITION', message: 'Đơn phải ở trạng thái Chờ hàng về mới ghi nhận nhập lại.' })
    }

    for (const item of order.items) {
      const entry = lines.find(l => l.variantId === item.variantId)
      if (!entry || entry.goodQty < 0 || entry.damagedQty < 0 || entry.goodQty + entry.damagedQty !== item.quantity) {
        throw new AppApiError({
          status: 400,
          code: 'RETURN_QTY_MISMATCH',
          message: `SKU ${item.sku}: tổng số máy đạt + số máy lỗi phải bằng đúng ${item.quantity}.`,
        })
      }
    }

    for (const item of order.items) {
      const entry = lines.find(l => l.variantId === item.variantId)!
      this.state.stockMovements.unshift({
        id: this.nextId('movement'),
        variantId: item.variantId,
        sku: item.sku,
        supplierId: null,
        referenceCode: null,
        unitCost: null,
        orderId: order.id,
        kind: 'RETURN',
        delta: entry.goodQty,
        damagedQty: entry.damagedQty,
        reason: entry.note?.trim() || `Nhận hoàn đơn ${order.orderCode}: ${entry.goodQty} đạt, ${entry.damagedQty} lỗi`,
        actorId: admin.id,
        actorName: admin.fullName,
        createdAt: now.toISOString(),
      })
    }

    order.status = 'RETURNED'
    if (order.paymentMethod === 'QR' && order.paymentStatus === 'PAID') {
      for (const tx of this.state.bankTransactions) {
        if (tx.orderId === order.id && tx.refundStatus === 'NONE') {
          tx.refundStatus = 'PENDING'
          tx.refundAmount = tx.amount
        }
      }
    }
    this.pushHistory(order, 'RETURNING', 'RETURNED', admin, 'Đã nhận đủ hàng hoàn và phân loại máy đạt / máy lỗi.', now)
    this.persist()
    return order
  }

  reportQrTransferred(orderId: number, userId: number): Order {
    const now = getVnNow()
    const order = this.getOrderById(orderId, userId)
    if (order.paymentMethod !== 'QR' || order.status !== 'PENDING') {
      throw new AppApiError({ status: 400, code: 'INVALID_QR_STATE', message: 'Đơn không ở trạng thái chờ chuyển khoản QR.' })
    }
    if (order.payBy && now.getTime() >= new Date(order.payBy).getTime()) {
      throw new AppApiError({ status: 400, code: 'QR_PAYBY_EXPIRED', message: 'Đã qua hạn chuyển khoản 15 phút.' })
    }
    if (!order.reportedAt) {
      order.reportedAt = now.toISOString()
      order.paymentStatus = 'PENDING_VERIFICATION'
      this.persist()
    }
    return order
  }

  recordBankTransaction(adminId: number, input: RecordBankTxInput): BankTransaction {
    const admin = this.requireAdmin(adminId)
    const ref = input.bankReference.trim().toUpperCase()
    const account = input.receivingAccount.trim()
    if (!ref) throw new AppApiError({ status: 400, code: 'REF_REQUIRED', message: 'Mã giao dịch ngân hàng không được để trống.' })
    if (input.amount <= 0) throw new AppApiError({ status: 400, code: 'INVALID_AMOUNT', message: 'Số tiền ghi có phải lớn hơn 0.' })

    const dup = this.state.bankTransactions.find(
      tx => tx.receivingAccount === account && tx.bankReference.toUpperCase() === ref,
    )
    if (dup) {
      throw new AppApiError({
        status: 409,
        code: 'DUPLICATE_BANK_REF',
        message: `Mã giao dịch ${ref} trên tài khoản ${account} đã được ghi nhận trước đó.`,
      })
    }

    const tx: BankTransaction = {
      id: this.nextId('bankTx'),
      receivingAccount: account,
      bankReference: ref,
      amount: Math.round(input.amount),
      content: input.content.trim(),
      creditedAt: input.creditedAt,
      orderId: null,
      status: 'UNMATCHED',
      recordedBy: admin.id,
      verifiedBy: null,
      verifiedAt: null,
      refundStatus: 'NONE',
      refundAmount: 0,
      refundReference: null,
      refundedBy: null,
      refundedAt: null,
      note: input.note?.trim() ?? '',
    }
    this.state.bankTransactions.unshift(tx)
    this.persist()
    return tx
  }

  verifyQrOrderWithTransactions(orderId: number, txIds: number[], adminId: number): Order {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const order = this.getOrderById(orderId, adminId)

    if (order.paymentMethod !== 'QR') {
      throw new AppApiError({ status: 400, code: 'NOT_QR_ORDER', message: 'Chỉ đối chiếu giao dịch cho đơn QR.' })
    }
    if (txIds.length === 0) {
      throw new AppApiError({ status: 400, code: 'NO_TX_SELECTED', message: 'Vui lòng chọn ít nhất một khoản ghi có ngân hàng.' })
    }

    const txs = txIds.map(id => {
      const tx = this.state.bankTransactions.find(t => t.id === id)
      if (!tx) throw new AppApiError({ status: 404, code: 'TX_NOT_FOUND', message: `Không tìm thấy giao dịch #${id}.` })
      if (tx.refundStatus === 'REFUNDED') {
        throw new AppApiError({ status: 409, code: 'ALREADY_REFUNDED', message: `Giao dịch ${tx.bankReference} đã hoàn tiền và bị khóa.` })
      }
      if (tx.orderId !== null || tx.status === 'VERIFIED') {
        throw new AppApiError({ status: 409, code: 'TX_ALREADY_USED', message: `Giao dịch ${tx.bankReference} đã được đối chiếu trước đó.` })
      }
      return tx
    })

    // Check hold expiry using current VN clock AFTER locking order
    if (order.status === 'PENDING' && order.holdUntil && now.getTime() >= new Date(order.holdUntil).getTime()) {
      this.expireOverdueQrOrders(now)
      // Still link late payment to original order & mark pending refund
      for (const tx of txs) {
        tx.orderId = order.id
        tx.status = 'VERIFIED'
        tx.verifiedBy = admin.id
        tx.verifiedAt = now.toISOString()
        tx.refundStatus = 'PENDING'
        tx.refundAmount = tx.amount
        tx.note = `${tx.note ? tx.note + ' · ' : ''}Tiền về sau khi đơn ${order.orderCode} hết hạn giữ — chờ hoàn thủ công`
      }
      this.persist()
      throw new AppApiError({
        status: 409,
        code: 'QR_HOLD_EXPIRED',
        message: `Đơn ${order.orderCode} đã hết hạn giữ hàng 30 phút nên không thể duyệt giao. Khoản tiền đã được gắn vào đơn gốc và chuyển sang Chờ hoàn thủ công.`,
      })
    }

    if (order.status === 'CANCELLED') {
      for (const tx of txs) {
        tx.orderId = order.id
        tx.status = 'VERIFIED'
        tx.verifiedBy = admin.id
        tx.verifiedAt = now.toISOString()
        tx.refundStatus = 'PENDING'
        tx.refundAmount = tx.amount
        tx.note = `${tx.note ? tx.note + ' · ' : ''}Tiền đến sau hủy đơn ${order.orderCode} — chờ hoàn`
      }
      this.persist()
      return order
    }

    if (order.status !== 'PENDING') {
      throw new AppApiError({ status: 400, code: 'ORDER_NOT_PENDING', message: 'Đơn không còn ở trạng thái chờ đối chiếu.' })
    }

    // Link selected transactions
    for (const tx of txs) {
      tx.orderId = order.id
      tx.status = 'VERIFIED'
      tx.verifiedBy = admin.id
      tx.verifiedAt = now.toISOString()
    }

    const totalMatched = this.state.bankTransactions
      .filter(tx => tx.orderId === order.id && tx.status === 'VERIFIED')
      .reduce((sum, tx) => sum + tx.amount - tx.refundAmount, 0)

    if (totalMatched < order.totalDue) {
      order.paymentStatus = 'REVIEW_REQUIRED'
      this.persist()
      throw new AppApiError({
        status: 400,
        code: 'UNDERPAID',
        message: `Đã ghi nhận ${totalMatched.toLocaleString('vi-VN')} đ, còn thiếu ${(order.totalDue - totalMatched).toLocaleString('vi-VN')} đ so với tổng đơn. Chưa duyệt giao.`,
      })
    }

    if (totalMatched > order.totalDue) {
      const excess = totalMatched - order.totalDue
      const lastTx = txs[txs.length - 1]
      lastTx.refundStatus = 'PENDING'
      lastTx.refundAmount = Math.min(lastTx.amount, excess)
      lastTx.note = `${lastTx.note ? lastTx.note + ' · ' : ''}Khách chuyển thừa ${excess.toLocaleString('vi-VN')} đ — theo dõi hoàn riêng`
    }

    order.paymentStatus = 'PAID'
    order.status = 'CONFIRMED'
    this.pushHistory(
      order,
      'PENDING',
      'CONFIRMED',
      admin,
      `Đối chiếu đủ ${order.totalDue.toLocaleString('vi-VN')} đ (${txs.map(t => t.bankReference).join(', ')}). Chuyển giữ tạm thành giữ đã xác nhận.`,
      now,
    )
    this.persist()
    return order
  }

  markBankTransactionRefund(
    txId: number,
    adminId: number,
    input: { status: 'PENDING' | 'REFUNDED'; refundAmount: number; refundReference?: string; note?: string },
  ): BankTransaction {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const tx = this.state.bankTransactions.find(t => t.id === txId)
    if (!tx) throw new AppApiError({ status: 404, code: 'TX_NOT_FOUND', message: 'Không tìm thấy giao dịch.' })
    if (tx.refundStatus === 'REFUNDED') {
      throw new AppApiError({ status: 409, code: 'ALREADY_REFUNDED', message: 'Giao dịch này đã hoàn tất hoàn tiền và đã bị khóa.' })
    }
    if (input.refundAmount <= 0 || input.refundAmount > tx.amount) {
      throw new AppApiError({ status: 400, code: 'INVALID_REFUND_AMOUNT', message: 'Số tiền hoàn phải lớn hơn 0 và không vượt số tiền nhận.' })
    }
    if (input.status === 'REFUNDED') {
      const ref = input.refundReference?.trim()
      if (!ref) throw new AppApiError({ status: 400, code: 'REFUND_REF_REQUIRED', message: 'Cần nhập mã hoàn tiền để chốt trạng thái Đã hoàn.' })
      if (this.state.bankTransactions.some(other => other.id !== tx.id && other.refundReference === ref)) {
        throw new AppApiError({ status: 409, code: 'DUPLICATE_REFUND_REF', message: `Mã hoàn tiền ${ref} đã tồn tại.` })
      }
      tx.refundReference = ref
      tx.refundedBy = admin.id
      tx.refundedAt = now.toISOString()
    }
    tx.refundStatus = input.status
    tx.refundAmount = Math.round(input.refundAmount)
    if (input.note?.trim()) tx.note = input.note.trim()
    this.persist()
    return tx
  }

  // ---------- Reviews ----------

  listReviewsByProduct(productId: number): Review[] {
    return this.state.reviews.filter(r => r.productId === productId && r.visible)
  }

  submitReview(userId: number, orderId: number, orderItemId: number, rating: number, body: string): Review {
    const user = this.findUserOrThrow(userId)
    const order = this.getOrderById(orderId, userId)
    if (order.userId !== userId) {
      throw new AppApiError({ status: 403, code: 'FORBIDDEN', message: 'Chỉ chủ đơn hàng mới được đánh giá.' })
    }
    if (order.status !== 'DELIVERED') {
      throw new AppApiError({ status: 400, code: 'ORDER_NOT_DELIVERED', message: 'Chỉ được đánh giá sau khi đơn hàng đã giao thành công.' })
    }
    const line = order.items.find(i => i.id === orderItemId)
    if (!line) throw new AppApiError({ status: 404, code: 'ITEM_NOT_FOUND', message: 'Không tìm thấy dòng sản phẩm trong đơn.' })
    if (this.state.reviews.some(r => r.orderItemId === orderItemId)) {
      throw new AppApiError({ status: 409, code: 'ALREADY_REVIEWED', message: 'Mỗi dòng đơn hàng chỉ được đánh giá một lần.' })
    }
    if (rating < 1 || rating > 5) {
      throw new AppApiError({ status: 400, code: 'INVALID_RATING', message: 'Điểm đánh giá từ 1 đến 5 sao.' })
    }

    const review: Review = {
      id: this.nextId('review'),
      orderItemId,
      orderId,
      productId: line.productId,
      userId: user.id,
      userName: user.fullName,
      sku: line.sku,
      rating,
      body: body.trim(),
      visible: true,
      createdAt: getVnNow().toISOString(),
    }
    this.state.reviews.unshift(review)
    this.persist()
    return review
  }

  // ---------- Stock & Suppliers ----------

  importStockBatch(
    adminId: number,
    input: { supplierId: number; referenceCode: string; lines: ImportBatchLine[]; note?: string },
  ): StockMovement[] {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    const refCode = input.referenceCode.trim().toUpperCase()
    if (!refCode) throw new AppApiError({ status: 400, code: 'BATCH_CODE_REQUIRED', message: 'Vui lòng nhập mã lô nhập.' })
    const supplier = this.state.suppliers.find(s => s.id === input.supplierId && s.active)
    if (!supplier) throw new AppApiError({ status: 400, code: 'INVALID_SUPPLIER', message: 'Nhà cung cấp không hợp lệ hoặc đã ngừng hoạt động.' })

    // Merge duplicate SKUs in batch
    const merged = new Map<number, ImportBatchLine>()
    for (const line of input.lines) {
      if (line.quantity <= 0 || line.unitCost <= 0) {
        throw new AppApiError({ status: 400, code: 'INVALID_IMPORT_LINE', message: 'Số lượng và đơn giá vốn phải lớn hơn 0.' })
      }
      const prev = merged.get(line.variantId)
      if (prev) {
        prev.quantity += line.quantity
        prev.unitCost = line.unitCost
      } else {
        merged.set(line.variantId, { ...line })
      }
    }
    if (merged.size === 0) throw new AppApiError({ status: 400, code: 'EMPTY_BATCH', message: 'Cần ít nhất một dòng SKU để nhập kho.' })

    for (const [variantId] of merged) {
      const dup = this.state.stockMovements.find(
        m => m.kind === 'IMPORT' && m.referenceCode === refCode && m.variantId === variantId,
      )
      if (dup) {
        throw new AppApiError({
          status: 409,
          code: 'DUPLICATE_IMPORT_BATCH',
          message: `Lô ${refCode} cho SKU ${dup.sku} đã được nhập trước đó. Hệ thống chặn nhập trùng lặp.`,
        })
      }
    }

    const created: StockMovement[] = []
    for (const line of merged.values()) {
      const variant = this.state.variants.find(v => v.id === line.variantId)
      if (!variant) throw new AppApiError({ status: 404, code: 'VARIANT_NOT_FOUND', message: 'Không tìm thấy SKU.' })
      const m: StockMovement = {
        id: this.nextId('movement'),
        variantId: line.variantId,
        sku: variant.sku,
        supplierId: supplier.id,
        referenceCode: refCode,
        unitCost: Math.round(line.unitCost),
        orderId: null,
        kind: 'IMPORT',
        delta: line.quantity,
        damagedQty: 0,
        reason: input.note?.trim() || `Nhập lô ${refCode} từ ${supplier.name}`,
        actorId: admin.id,
        actorName: admin.fullName,
        createdAt: now.toISOString(),
      }
      this.state.stockMovements.unshift(m)
      created.push(m)
    }

    this.persist()
    return created
  }

  adjustStock(adminId: number, variantId: number, delta: number, reason: string): StockMovement {
    const admin = this.requireAdmin(adminId)
    const now = getVnNow()
    if (!reason.trim()) {
      throw new AppApiError({ status: 400, code: 'REASON_REQUIRED', message: 'Điều chỉnh kiểm kê bắt buộc có lý do.' })
    }
    if (delta === 0) {
      throw new AppApiError({ status: 400, code: 'ZERO_DELTA', message: 'Số lượng chênh lệch phải khác 0.' })
    }
    const inv = this.getSkuInventory(variantId, now)
    const nextOnHand = inv.onHand + delta
    const totalHeld = inv.temporaryQty + inv.confirmedQty
    if (nextOnHand < totalHeld) {
      throw new AppApiError({
        status: 409,
        code: 'BELOW_HELD_STOCK',
        message: `Không thể điều chỉnh tồn SKU ${inv.sku} xuống ${nextOnHand} vì đang giữ ${totalHeld} máy cho các đơn hàng. Hãy xử lý đơn đang giữ trước.`,
      })
    }
    const movement: StockMovement = {
      id: this.nextId('movement'),
      variantId,
      sku: inv.sku,
      supplierId: null,
      referenceCode: null,
      unitCost: null,
      orderId: null,
      kind: 'ADJUSTMENT',
      delta,
      damagedQty: 0,
      reason: reason.trim(),
      actorId: admin.id,
      actorName: admin.fullName,
      createdAt: now.toISOString(),
    }
    this.state.stockMovements.unshift(movement)
    this.persist()
    return movement
  }

  upsertSupplier(adminId: number, input: Omit<Supplier, 'id'> & { id?: number }): Supplier {
    this.requireAdmin(adminId)
    const code = input.code.trim().toUpperCase()
    const dup = this.state.suppliers.find(s => s.code.toUpperCase() === code && s.id !== input.id)
    if (dup) throw new AppApiError({ status: 409, code: 'SUPPLIER_EXISTS', message: `Mã nhà cung cấp ${code} đã tồn tại.` })
    if (input.id) {
      const existing = this.state.suppliers.find(s => s.id === input.id)
      if (!existing) throw new AppApiError({ status: 404, code: 'SUPPLIER_NOT_FOUND', message: 'Không tìm thấy nhà cung cấp.' })
      Object.assign(existing, { ...input, code })
      this.persist()
      return existing
    }
    const created: Supplier = { ...input, id: this.nextId('supplier'), code }
    this.state.suppliers.push(created)
    this.persist()
    return created
  }

  toggleSupplierActive(adminId: number, supplierId: number): Supplier {
    this.requireAdmin(adminId)
    const s = this.state.suppliers.find(item => item.id === supplierId)
    if (!s) throw new AppApiError({ status: 404, code: 'SUPPLIER_NOT_FOUND', message: 'Không tìm thấy nhà cung cấp.' })
    s.active = !s.active
    this.persist()
    return s
  }
}

export const mockStore = new MockStore()
