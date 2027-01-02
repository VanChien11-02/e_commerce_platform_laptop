export type StockMovementKind = 'IMPORT' | 'EXPORT' | 'RETURN' | 'ADJUSTMENT'

export interface InventorySku {
  variantId: number
  productId: number
  productName: string
  sku: string
  configuration: string
  active: boolean
  onHand: number
  temporaryQty: number
  confirmedQty: number
  availableQty: number
}

export interface StockMovement {
  id: number
  variantId: number
  sku: string
  kind: StockMovementKind
  delta: number
  damagedQty: number
  supplierId: number | null
  supplierCode: string | null
  referenceCode: string | null
  unitCost: number | null
  orderId: number | null
  reason: string | null
  actorId: number | null
  actorName: string | null
  createdAt: string
}

export interface Supplier {
  id: number
  code: string
  name: string
  phone: string | null
  email: string | null
  address: string | null
  active: boolean
}

export interface ImportBatchLine {
  variantId: number
  quantity: number
  unitCost: number
}

export interface ImportStockBatchInput {
  supplierId: number
  referenceCode: string
  lines: ImportBatchLine[]
  note?: string | null
}

export interface ImportStockBatchResponse {
  referenceCode: string
  supplierId: number
  replayed: boolean
  movements: StockMovement[]
}

export interface SaveSupplierInput {
  code: string
  name: string
  phone?: string | null
  email?: string | null
  address?: string | null
  active: boolean
}

export interface MovementFilter {
  variantId?: number
  kind?: StockMovementKind
  referenceCode?: string
}
