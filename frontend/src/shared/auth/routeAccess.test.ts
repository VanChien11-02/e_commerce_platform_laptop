import { describe, expect, it } from 'vitest'
import { resolveRouteAccess } from './routeAccess'

describe('resolveRouteAccess', () => {
  it('allows anyone on PUBLIC routes', () => {
    expect(resolveRouteAccess(null, 'PUBLIC')).toBe('ALLOW')
    expect(resolveRouteAccess('CUSTOMER', 'PUBLIC')).toBe('ALLOW')
    expect(resolveRouteAccess('ADMIN', 'PUBLIC')).toBe('ALLOW')
  })

  it('redirects guests to login on AUTH routes and allows signed-in roles', () => {
    expect(resolveRouteAccess(null, 'AUTH')).toBe('REDIRECT_LOGIN')
    expect(resolveRouteAccess('CUSTOMER', 'AUTH')).toBe('ALLOW')
    expect(resolveRouteAccess('ADMIN', 'AUTH')).toBe('ALLOW')
  })

  it('redirects guests to login, forbids CUSTOMER, and allows ADMIN on ADMIN routes', () => {
    expect(resolveRouteAccess(null, 'ADMIN')).toBe('REDIRECT_LOGIN')
    expect(resolveRouteAccess('CUSTOMER', 'ADMIN')).toBe('FORBIDDEN')
    expect(resolveRouteAccess('ADMIN', 'ADMIN')).toBe('ALLOW')
  })
})
