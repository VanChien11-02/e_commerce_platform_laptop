import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { expect, it, vi } from 'vitest'
import { ProfilePage } from '../user/pages/ProfilePage'
import { LoginPage } from './pages/LoginPage'
import { RegisterPage } from './pages/RegisterPage'

vi.mock('../../shared/auth/AuthContext', () => ({
  useAuth: () => ({ user: { id: 9, email: 'test@example.org', role: 'CUSTOMER' } }),
}))

it.each([
  { Page: LoginPage, labels: ['mật khẩu'] },
  { Page: RegisterPage, labels: ['mật khẩu', 'mật khẩu nhập lại'] },
  { Page: ProfilePage, labels: ['mật khẩu hiện tại', 'mật khẩu mới', 'mật khẩu xác nhận'] },
])('starts each password masked with its own non-submit button in $Page.name', ({ Page, labels }) => {
  const client = new QueryClient()
  client.setQueryData(['profile', 9], { id: 9, fullName: 'An' })
  const html = renderToStaticMarkup(
    <MemoryRouter><QueryClientProvider client={client}><Page /></QueryClientProvider></MemoryRouter>,
  )
  const inputs = html.match(/<input [^>]*type="password"[^>]*>/g) ?? []
  expect(inputs).toHaveLength(labels.length)
  labels.forEach((label, index) => {
    const id = inputs[index].match(/ id="([^"]+)"/)?.[1]
    expect(id).toBeTruthy()
    const button = html.match(new RegExp('<button [^>]*aria-controls="' + id + '"[^>]*>'))?.[0]
    expect(button).toContain('type="button"')
    expect(button).toContain(`aria-label="Hiện ${label}"`)
  })
})
