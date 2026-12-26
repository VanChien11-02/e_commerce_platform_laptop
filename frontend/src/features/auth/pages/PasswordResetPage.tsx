import { ArrowLeft, KeyRound, Mail, MailCheck } from 'lucide-react'
import { useEffect, useLayoutEffect, useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { passwordRule, validateNewPassword } from '../../../shared/auth/password'
import { Button, Card, ErrorBanner, PasswordInput, useToast } from '../../../shared/ui'
import { forgotPassword, resetPassword, verifyOtp } from '../api'
import { createResetSubmission } from '../resetSubmission'

const steps = {
  email: { number: 1, title: 'Quên mật khẩu?', icon: Mail },
  otp: { number: 2, title: 'Xác minh email', icon: MailCheck },
  password: { number: 3, title: 'Đặt lại mật khẩu', icon: KeyRound },
}
const field = 'w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none'
const link = 'font-semibold text-blue-600 hover:underline'

export function PasswordResetPage({ step }: { step: keyof typeof steps }) {
  const navigate = useNavigate()
  const { state } = useLocation()
  const { toast } = useToast()
  const [error, setError] = useState('')
  const [passwordError, setPasswordError] = useState('')
  const [busy, setBusy] = useState(false)
  const [invalidGrant, setInvalidGrant] = useState(false)
  const [submission] = useState(() => createResetSubmission(pending => {
    setBusy(pending)
    if (pending) {
      setError('')
      setPasswordError('')
    }
  }, failure => {
    const problem = normalizeApiError(failure)
    if (problem.code === 'INVALID_OR_EXPIRED_RESET_TOKEN') setInvalidGrant(true)
    else if (problem.fieldErrors?.newPassword) return setPasswordError(problem.fieldErrors.newPassword)
    setError(problem.message)
  }))
  useLayoutEffect(() => submission.cancel, [submission])
  const [now, setNow] = useState(Date.now)
  const [otp, setOtp] = useState('')
  const { number, title, icon: Icon } = steps[step]
  const email = state?.email
  const requestId = state?.requestId
  const elapsed = Math.max(0, Math.floor((now - state?.sentAt) / 1000))
  const remaining = Math.max(0, 300 - elapsed)

  useEffect(() => {
    if (step !== 'otp') return
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [step])

  if (isModuleMockEnabled('auth')) return <Navigate to="/login" replace />
  if ((step === 'otp' && (!email || !Number.isFinite(state?.sentAt))) ||
      (step === 'password' && !requestId)) return <Navigate to="/forgot-password" replace />

  function send(address: string) {
    void submission.run(() => forgotPassword(address), () => {
      setOtp('')
      const sentAt = Date.now()
      setNow(sentAt)
      navigate('/verify-otp', { replace: true, state: { email: address, sentAt } })
    })
  }

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    if (step === 'email') return send(String(form.get('email')).trim())
    if (step === 'otp') {
      void submission.run(() => verifyOtp(email, otp), id => {
        // Lịch sử riêng của tab chỉ giữ UUID yêu cầu sau F5. Cookie HttpOnly xác thực bước cuối.
        navigate('/reset-password', { replace: true, state: { requestId: id } })
      })
      return
    }
    setError('')
    const password = String(form.get('newPassword')).trim()
    const validation = validateNewPassword(password)
    if (validation !== true) return setPasswordError(validation)
    if (password !== String(form.get('confirmPassword')).trim()) return setError('Mật khẩu xác nhận chưa khớp.')
    void submission.run(() => resetPassword(requestId, password), () => {
      toast('Đã đặt lại mật khẩu. Hãy đăng nhập bằng mật khẩu mới.', 'success')
      navigate('/login', { replace: true })
    })
  }

  return (
    <div className="container-app py-12">
      <div className="mx-auto max-w-md space-y-5">
        <div className="text-center">
          <div className="mx-auto grid h-12 w-12 place-items-center rounded-2xl bg-blue-600 text-white shadow-md shadow-blue-600/25">
            <Icon size={24} aria-hidden="true" />
          </div>
          <p className="mt-4 text-xs font-semibold text-blue-600">Bước {number} / 3</p>
          <h1 className="mt-1 text-2xl font-extrabold text-slate-900">{title}</h1>
        </div>
        <Card className="space-y-4 p-6">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <form className="space-y-4" onSubmit={onSubmit}>
            {step === 'email' && <>
              <p className="text-sm text-slate-600">Nhập email đã đăng ký để nhận mã xác minh gồm 6 chữ số.</p>
              <div>
                <label htmlFor="reset-email" className="mb-1.5 block text-xs font-semibold text-slate-700">Email</label>
                <input id="reset-email" className={field} name="email" autoComplete="email" type="email"
                  placeholder="ban@example.org" required />
              </div>
            </>}
            {step === 'otp' && <>
              <p className="text-sm text-slate-600">
                Nếu tài khoản đủ điều kiện, bạn sẽ nhận được mã qua <strong className="break-all">{email}</strong>.
                Hãy kiểm tra cả thư rác.
              </p>
              <div>
                <label htmlFor="reset-otp" className="mb-1.5 block text-xs font-semibold text-slate-700">Mã OTP</label>
                <input id="reset-otp" name="otp" autoComplete="one-time-code" inputMode="numeric" required
                  className={field + ' text-center font-mono text-xl tracking-[0.35em]'}
                  placeholder="000000" value={otp} onChange={e => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))} />
                <p className="mt-2 text-center text-xs font-medium text-slate-600">
                  {remaining ? `Mã còn hiệu lực tối đa ${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, '0')}`
                    : 'Mã đã hết hạn. Hãy yêu cầu mã mới.'}
                </p>
              </div>
            </>}
            {step === 'password' && <>
              <p className="text-sm text-slate-600">{passwordRule} Chọn mật khẩu khác mật khẩu hiện tại.</p>
              <div>
                <PasswordInput label="Mật khẩu mới" toggleLabel="mật khẩu mới"
                  error={passwordError} onChange={() => setPasswordError('')}
                  name="newPassword" autoComplete="new-password" required />
              </div>
              <div>
                <PasswordInput label="Xác nhận mật khẩu mới" toggleLabel="mật khẩu xác nhận"
                  name="confirmPassword" autoComplete="new-password" required />
              </div>
            </>}
            <Button type="submit" className="w-full" size="lg"
              disabled={busy || invalidGrant || (step === 'otp' && (otp.length !== 6 || !remaining))}>
              {busy ? 'Đang xử lý…' : step === 'email' ? 'Gửi mã OTP' : step === 'otp' ? 'Xác minh OTP' : 'Đặt lại mật khẩu'}
            </Button>
          </form>
          {step === 'otp' && <div className="flex items-center justify-between text-sm">
            <Link to="/forgot-password" replace className={link}>Đổi email</Link>
            <button type="button" disabled={busy || elapsed < 60}
              className={link + ' cursor-pointer disabled:cursor-default disabled:text-slate-500 disabled:no-underline'}
              onClick={() => send(email)}>
              {elapsed < 60 ? `Gửi lại sau ${60 - elapsed}s` : 'Gửi lại mã'}
            </button>
          </div>}
          {step === 'password' && invalidGrant && <Link className={link + ' block text-center text-sm'} to="/forgot-password" replace>
            Yêu cầu mã mới
          </Link>}
          <Link className="flex items-center justify-center gap-2 text-sm font-medium text-slate-600 hover:text-blue-600"
            to="/login" replace><ArrowLeft size={16} />Quay lại đăng nhập</Link>
        </Card>
      </div>
    </div>
  )
}
