import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, useRoutes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { authRoutes } from './routes'
import { forgotPassword, resetPassword, verifyOtp } from './api'

vi.mock('../../shared/auth/AuthContext', () => ({ useAuth: () => ({}) }))
afterEach(() => vi.unstubAllEnvs())

function Page() {
  return useRoutes(authRoutes)
}

function render(pathname: string, state?: object) {
  return renderToStaticMarkup(
    <MemoryRouter initialEntries={[{ pathname, state }]}><Page /></MemoryRouter>,
  )
}

it('offers email recovery only for real auth', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', '')
  expect(render('/login')).not.toContain('href="/forgot-password"')
  expect(render('/forgot-password')).not.toContain('<form')
  await expect(forgotPassword('test@example.org')).rejects.toThrow(/API thật/)
  await expect(verifyOtp('test@example.org', '000001')).rejects.toThrow(/API thật/)
  await expect(resetPassword('request', 'fixture')).rejects.toThrow(/API thật/)
})

it('shows a single OTP field, countdown and masked password confirmation after reload', () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user')
  expect(render('/login')).toContain('href="/forgot-password"')
  expect(render('/forgot-password')).toContain('name="email"')
  const otp = render('/verify-otp', { email: 'test@example.org', sentAt: Date.now() })
  expect(otp).toContain('autoComplete="one-time-code"')
  expect(otp).toContain('Gửi lại')
  expect(otp).toContain('Đổi email')
  expect(render('/reset-password')).not.toContain('name="newPassword"')
  const reset = render('/reset-password', { requestId: crypto.randomUUID() })
  expect(reset).not.toContain('Yêu cầu mã mới')
  expect(reset.match(/type="password"/g)).toHaveLength(2)
  expect(reset.match(/aria-label="Hiện mật khẩu/g)).toHaveLength(2)
})
