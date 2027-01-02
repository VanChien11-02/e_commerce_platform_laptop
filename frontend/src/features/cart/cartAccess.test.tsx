import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { canOpenCart, canUseDemoCheckout } from './cartAccess'

vi.mock('../../shared/auth/AuthContext', () => ({
  useAuth: () => ({ role: 'CUSTOMER', initializing: false, switchDemoAccount: () => {} }),
}))
afterEach(() => { vi.unstubAllEnvs() })

it.each([
  ['', true], ['auth,user', false], ['cart', true], ['auth,user,cart', true], ['user,cart', true],
])('gates the cart for module configuration %s', (modules, expected) => {
  vi.stubEnv('VITE_USE_MOCK', 'true'); vi.stubEnv('VITE_REAL_MODULES', modules)
  expect(canOpenCart()).toBe(expected)
  expect(canUseDemoCheckout()).toBe(modules === '')
  const rendered = renderToStaticMarkup(<MemoryRouter><RequireCustomer feature="cart"><p>Cart content</p></RequireCustomer></MemoryRouter>)
  expect(rendered.includes('Cart content')).toBe(expected)
})

it('opens the real cart guard while keeping checkout and other customer routes blocked', () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,cart')
  const cart = renderToStaticMarkup(<MemoryRouter><RequireCustomer feature="cart"><p>Cart content</p></RequireCustomer></MemoryRouter>)
  const checkout = renderToStaticMarkup(<MemoryRouter><RequireCustomer feature="checkout"><p>Checkout content</p></RequireCustomer></MemoryRouter>)
  expect(cart).toContain('Cart content')
  expect(checkout).not.toContain('Checkout content')
})
