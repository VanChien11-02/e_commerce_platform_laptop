import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, useRoutes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { authRoutes } from './routes'
import { forgotPassword, resetPassword, verifyOtp } from './api'
import { createResetSubmission } from './resetSubmission'

vi.mock('../../shared/auth/AuthContext', () => ({ useAuth: () => ({}) }))
afterEach(() => vi.unstubAllEnvs())

it.each(['success', 'failure'])('ignores late %s after leaving a recovery step, even when remounted', async outcome => {
  const updates: string[] = []
  const submission = createResetSubmission(value => updates.push(value ? 'busy' : 'idle'), () => updates.push('error'))
  let finish!: () => void
  const delayed = new Promise<string>((resolve, reject) => {
    finish = () => outcome === 'success' ? resolve('old') : reject(new Error('offline'))
  })
  const old = submission.run(() => delayed, id => updates.push('navigate:' + id))
  submission.cancel()
  updates.length = 0
  let finishNext!: () => void
  const current = submission.run(() => new Promise<void>(resolve => { finishNext = resolve }), () => updates.push('toast'))
  finish()
  await old
  expect(updates).toEqual(['busy'])
  finishNext()
  await current
  expect(updates).toEqual(['busy', 'toast', 'idle'])
})

it('accepts only one submission in the same tick and lets the user retry a failed request', async () => {
  const updates: string[] = []
  const submission = createResetSubmission(() => {}, () => updates.push('error'))
  const first = submission.run(async () => { throw new Error('offline') }, () => updates.push('navigate'))
  const duplicate = submission.run(async () => { updates.push('sent twice') }, () => updates.push('navigate'))
  await Promise.all([first, duplicate])
  await submission.run(async () => 'new', id => updates.push('navigate:' + id))
  expect(updates).toEqual(['error', 'navigate:new'])
})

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
