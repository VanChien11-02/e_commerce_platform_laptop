export interface CartLineView {
  id: number
  variantId: number
  productId: number
  productName: string
  slug: string
  sku: string
  configuration: string
  warrantyMonths: number
  quantity: number
  unitPrice: number | null
  lineTotal: number | null
  availableQty: number
  active: boolean
  coverImage: string
}

export interface CartProductChoice { productId: number; name: string; slug: string; coverImageUrl: string }
export interface CartVariantChoice {
  id: number; sku: string; cpuModel: string; ramGb: number; ssdGb: number
  gpuModel: string; color: string; effectivePrice: number; availableQty: number
}
