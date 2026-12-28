export type { Review } from '../../shared/mock/types'

export interface PublicReview {
  id: number
  userName: string
  sku: string
  configuration?: string
  rating: number
  body: string
  createdAt: string
}
