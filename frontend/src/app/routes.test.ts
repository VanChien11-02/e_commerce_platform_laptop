import { describe, expect, it } from 'vitest'
import { matchRoutes } from 'react-router-dom'
import { isValidElement } from 'react'
import { RequireCustomer } from '../shared/auth/RouteGuards'
import { routes } from './routes'

describe('Module routes (all 20 storefront & admin screens)', () => {
  it.each(['/cart', '/checkout', '/orders', '/orders/42', '/orders/42/payment', '/orders/42/review'])('guards %s for customers', path => {
    const element = matchRoutes(routes, path)?.at(-1)?.route.element
    expect(isValidElement(element) && element.type).toBe(RequireCustomer)
  })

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
    '/admin/reviews',
    '/admin/maintenance',
  ])('registers %s', path => {
    const matches = matchRoutes(routes, path)
    expect(matches).not.toBeNull()
    expect(matches?.at(-1)?.route.path).not.toBe('*')
  })
})
