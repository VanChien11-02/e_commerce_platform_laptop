import { describe, expect, it } from 'vitest'
import { matchRoutes } from 'react-router-dom'
import { routes } from './routes'

describe('Module routes', () => {
  it.each(['/', '/login', '/profile', '/products', '/cart', '/checkout',
    '/orders', '/orders/42/payment', '/orders/42/review', '/admin',
    '/admin/products', '/admin/vouchers', '/admin/orders', '/admin/payments',
    '/admin/inventory', '/admin/users'])('registers %s', path => {
    const matches = matchRoutes(routes, path)
    expect(matches).not.toBeNull()
    expect(matches?.at(-1)?.route.path).not.toBe('*')
  })
})
