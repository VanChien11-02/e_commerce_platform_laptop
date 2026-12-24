import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore, type PlaceOrderInput } from '../../shared/mock/mockStore'
import type { Order } from './types'

export async function submitCheckoutOrder(input: PlaceOrderInput): Promise<Order> {
  if (isModuleMockEnabled('checkout')) {
    return mockStore.placeOrder(input)
  }
  // TV2 điều phối POST /api/v1/checkout/orders kèm requestKey chống trùng
  const res = await httpClient.post<Order>('/checkout/orders', input)
  return res.data
}
