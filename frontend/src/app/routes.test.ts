import { describe, expect, it } from 'vitest'
import { matchRoutes } from 'react-router-dom'
import { routes } from './routes'

describe('Module routes (all 20 storefront & admin screens)', () => {
  it.each([
    '/',
    '/login',
    '/register',
    '/profile',
    '/products',
    '/products/laptop-a15',
    '/cart',
    '/checkout',
    '/orders',
    '/orders/42',
    '/orders/42/payment',
    '/orders/42/review',
    '/admin',
    '/admin/users',
    '/admin/products',
    '/admin/vouchers',
    '/admin/orders',
    '/admin/payments',
    '/admin/inventory',
    '/admin/suppliers',
  ])('registers %s', path => {
    const matches = matchRoutes(routes, path)
    expect(matches).not.toBeNull()
    expect(matches?.at(-1)?.route.path).not.toBe('*')
  })
})
