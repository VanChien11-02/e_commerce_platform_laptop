export interface ZaloPublicConfig {
  available: boolean
  url: string | null
  phone: string | null
  displayName: string
  buttonLabel: string
}

export interface AiChatConfig {
  enabled: boolean
  aiConfigured: boolean
  assistantName: string
  assistantSubtitle: string
  maxMessageLength: number
  quickQuestions: string[]
  zalo: ZaloPublicConfig
}

export interface RecommendedProduct {
  productId: number
  variantId: number
  slug: string
  sku: string
  name: string
  brandName: string
  categories: string[]
  cpu: string
  gpu: string
  gpuType: 'INTEGRATED' | 'DEDICATED' | string
  ramGb: number
  ssdGb: number
  screen: string | null
  weightGrams: number | null
  color: string
  warrantyMonths: number
  listPrice: number
  salePrice: number | null
  effectivePrice: number
  discountAmount: number
  discountPercent: number
  availableQty: number
  inStock: boolean
  active: boolean
  description: string
  imageUrl: string | null
  productUrl: string
  matchScore: number
  matchReasons: string[]
}

export interface ComparisonRow {
  criterion: string
  values: string[]
  winnerIndex: number | null
}

export interface ProductComparison {
  title: string
  products: RecommendedProduct[]
  rows: ComparisonRow[]
  verdict: string
}

export interface ZaloHandoff {
  recommended: boolean
  available: boolean
  reason: string | null
  message: string | null
  zaloUrl: string | null
  zaloPhone: string | null
  buttonLabel: string
}

export interface CustomerNeedsSummary {
  useCase: string | null
  minBudget: number | null
  maxBudget: number | null
  preferredBrand: string | null
  minRamGb: number | null
  minSsdGb: number | null
  dedicatedGpu: boolean | null
  lightweightPreferred: boolean | null
  mentionedSoftware: string[]
}

export interface ChatApiResponse {
  sessionId: string
  message: string
  timestamp: string
  providerStatus: string
  recommendations: RecommendedProduct[]
  comparison: ProductComparison | null
  handoff: ZaloHandoff | null
  suggestedFollowUps: string[]
  extractedNeeds: CustomerNeedsSummary | null
}

export interface NewConversationResponse {
  sessionId: string
  createdAt: string
  welcomeMessage: string
  quickQuestions: string[]
}

export interface CompareApiResponse {
  summary: string
  comparison: ProductComparison
  products: RecommendedProduct[]
  recommendation: string
  handoff: ZaloHandoff | null
}

export interface ChatMessageItem {
  id: string
  role: 'user' | 'assistant'
  content: string
  timestamp: string
  providerStatus?: string
  recommendations?: RecommendedProduct[]
  comparison?: ProductComparison | null
  handoff?: ZaloHandoff | null
  suggestedFollowUps?: string[]
}
