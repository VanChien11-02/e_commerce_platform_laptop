export type UserRole = 'CUSTOMER' | 'ADMIN'

export type GpuType = 'INTEGRATED' | 'DEDICATED'

export type DiscountType = 'FIXED' | 'PERCENTAGE'

export type OrderStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'SHIPPING'
  | 'DELIVERED'
  | 'RETURNING'
  | 'RETURNED'
  | 'CANCELLED'

export type PaymentMethod = 'COD' | 'QR'

export type DeliveryMethod = 'PICKUP' | 'STANDARD' | 'EXPRESS'
export interface DeliverySnapshot {
  quoteId: string; method: DeliveryMethod; provider: string; originAddress: string; destinationAddress: string
  distanceMeters: number | null; fee: number; etaLabel: string; policyVersion: string
}

export type PaymentStatus =
  | 'UNPAID'
  | 'PENDING_VERIFICATION'
  | 'PAID'
  | 'EXPIRED'
  | 'REVIEW_REQUIRED'

export type BankTransactionStatus = 'UNMATCHED' | 'VERIFIED'

export type RefundStatus = 'NONE' | 'PENDING' | 'REFUNDED'

export type StockMovementKind = 'IMPORT' | 'EXPORT' | 'RETURN' | 'ADJUSTMENT'

export interface User {
  id: number
  email: string
  fullName: string
  phone: string
  address: string
  role: UserRole
  deletedAt: string | null
  password: string
  createdAt: string
}

export interface Brand {
  id: number
  name: string
  slug: string
}

export interface Category {
  id: number
  name: string
  slug: string
}

export interface Cpu {
  id: number
  brand: string
  series: string
  model: string
}

export interface Gpu {
  id: number
  brand: string
  model: string
  type: GpuType
}

export interface ProductImage {
  id: number
  productId: number
  url: string
  position: number
}

export interface Product {
  id: number
  brandId: number
  categoryIds: number[]
  slug: string
  name: string
  generation: string
  screen: string
  weightKg: number
  description: string
  highlights: string
  limitations: string
  active: boolean
}

export interface ProductVariant {
  id: number
  productId: number
  sku: string
  cpuId: number
  ramGb: number
  ssdGb: number
  gpuId: number
  color: string
  listPrice: number
  salePrice: number | null
  warrantyMonths: number
  active: boolean
}

export interface SkuInventory {
  variantId: number
  sku: string
  onHand: number
  temporaryQty: number
  confirmedQty: number
  availableQty: number
}

export interface CartItem {
  id: number
  userId: number
  variantId: number
  quantity: number
}

export interface Voucher {
  id: number
  code: string
  title: string
  discountType: DiscountType
  discountValue: number
  maxDiscount: number | null
  minOrderSubtotal: number
  usageLimit: number | null
  usageLimitPerUser: number | null
  startsAt: string
  endsAt: string
  active: boolean
}

export interface OrderMoneySummary {
  totalDue: number
  received: number
  refundPending: number
  refunded: number
  collectOnDelivery: number
}

export interface OrderItem {
  id: number
  orderId: number
  variantId: number
  productId: number
  sku: string
  productName: string
  configuration: string
  unitPrice: number
  quantity: number
  lineTotal: number
  warrantyMonths: number
  warrantyStartsOn?: string | null
  warrantyExpiresOn?: string | null
  warrantyActive?: boolean | null
  reviewed?: boolean
}

export interface OrderStatusHistory {
  id: number
  orderId: number
  fromStatus: OrderStatus | null
  toStatus: OrderStatus
  actorId: number | null
  actorName: string
  note: string
  createdAt: string
}

export interface Order {
  delivery?: DeliverySnapshot | null
  id: number
  orderCode: string
  userId: number
  requestKey: string
  recipientName: string
  recipientPhone: string
  shippingAddress: string
  paymentMethod: PaymentMethod
  status: OrderStatus
  paymentStatus: PaymentStatus
  voucherId: number | null
  voucherCode: string | null
  subtotal: number
  discountAmount: number
  shippingFee: number
  totalDue: number
  transferCode: string | null
  payBy: string | null
  holdUntil: string | null
  reportedAt: string | null
  paidAt?: string | null
  shippingTrackingCode: string | null
  cancelReason: string | null
  failureReason: string | null
  deliveredAt: string | null
  createdAt: string
  customerCancellable?: boolean
  money?: OrderMoneySummary
  items: OrderItem[]
  history: OrderStatusHistory[]
}

export interface Review {
  id: number
  orderItemId: number
  orderId: number
  productId: number
  userId: number
  userName: string
  sku: string
  rating: number
  body: string
  visible: boolean
  createdAt: string
}

export interface BankTransaction {
  id: number
  receivingAccount: string
  bankReference: string
  amount: number
  content: string
  creditedAt: string
  orderId: number | null
  status: BankTransactionStatus
  recordedBy: number
  verifiedBy: number | null
  verifiedAt: string | null
  refundStatus: RefundStatus
  refundAmount: number
  refundReference: string | null
  refundedBy: number | null
  refundedAt: string | null
  note: string
}

export interface Supplier {
  id: number
  code: string
  name: string
  contactPhone: string
  contactEmail: string
  active: boolean
}

export interface StockMovement {
  id: number
  variantId: number
  sku: string
  supplierId: number | null
  referenceCode: string | null
  unitCost: number | null
  orderId: number | null
  kind: StockMovementKind
  delta: number
  damagedQty: number
  reason: string
  actorId: number
  actorName: string
  createdAt: string
}

export interface MockDatabaseState {
  users: User[]
  brands: Brand[]
  categories: Category[]
  cpus: Cpu[]
  gpus: Gpu[]
  products: Product[]
  productImages: ProductImage[]
  variants: ProductVariant[]
  cartItems: CartItem[]
  vouchers: Voucher[]
  orders: Order[]
  reviews: Review[]
  bankTransactions: BankTransaction[]
  suppliers: Supplier[]
  stockMovements: StockMovement[]
  nextIds: Record<string, number>
}
