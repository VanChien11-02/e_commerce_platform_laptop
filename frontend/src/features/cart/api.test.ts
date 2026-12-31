import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import * as api from './api'

afterEach(() => { vi.unstubAllEnvs(); vi.restoreAllMocks() })

it('uses session ownership and minimal payloads for real cart CRUD', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,cart')
  const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { id: 42 } } as never)
  const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: { id: 42 } } as never)
  const remove = vi.spyOn(httpClient, 'delete').mockResolvedValue({} as never)
  await api.fetchCart(99)
  await api.addCartItem(99, 12, 2)
  await api.updateCartItemQty(99, 42, 3)
  await api.deleteCartItem(99, 42)
  expect(get).toHaveBeenCalledWith('/cart')
  expect(post).toHaveBeenCalledWith('/cart/items', { variantId: 12, quantity: 2 })
  expect(patch).toHaveBeenCalledWith('/cart/items/42', { quantity: 3 })
  expect(remove).toHaveBeenCalledWith('/cart/items/42')
})

it('maps demo cart into the same flat DTO and keeps separate owners', async () => {
  vi.stubEnv('VITE_REAL_MODULES', '')
  vi.stubEnv('VITE_USE_MOCK', 'true')
  mockStore.reset()
  const candidate = mockStore.getState().variants.find(v => v.active && mockStore.getSkuInventory(v.id).availableQty >
    (mockStore.getCart(1).find(line => line.variantId === v.id)?.quantity ?? 0))!
  await api.addCartItem(1, candidate.id, 1)
  const rows = await api.fetchCart(1)
  const line = rows.find(l => l.variantId === candidate.id)!
  expect(line).toMatchObject({ productName: expect.any(String), sku: expect.any(String), active: true })
  expect(line).not.toHaveProperty('product')
  expect(line).not.toHaveProperty('userId')
  expect((await api.fetchCart(2)).some(l => l.id === line.id)).toBe(false)
})
