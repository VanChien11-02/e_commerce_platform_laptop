import { Laptop, Lock, Mail } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { Button, Card, ErrorBanner, useToast } from '../../../shared/ui'
import type { LoginPayload } from '../types'

const DEMO_ACCOUNTS = [
  { label: 'Khách A (nguyenvana@demo.vn)', email: 'nguyenvana@demo.vn', password: 'password123' },
  { label: 'Khách B (tranthib@demo.vn)', email: 'tranthib@demo.vn', password: 'password123' },
  { label: 'Admin (admin@laptopstore.vn)', email: 'admin@laptopstore.vn', password: 'admin123' },
]

export function LoginPage() {
  const { login } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [serverError, setServerError] = useState('')
  const {
    register,
    handleSubmit,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<LoginPayload>({ defaultValues: { email: '', password: '' } })

  const redirect = searchParams.get('redirect')

  const onSubmit = async (values: LoginPayload) => {
    setServerError('')
    try {
      const user = await login(values.email, values.password)
      toast(`Chào mừng ${user.fullName}!`, 'success')
      if (redirect && /^\/(?![\/\\])/.test(redirect)) {
        navigate(redirect, { replace: true })
      } else {
        navigate(user.role === 'ADMIN' ? '/admin' : '/', { replace: true })
      }
    } catch (err) {
      setServerError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="container-app py-12">
      <div className="mx-auto max-w-md space-y-5">
        <div className="text-center">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-md shadow-blue-600/25">
            <Laptop size={24} />
          </div>
          <h1 className="mt-4 text-2xl font-extrabold text-slate-900">Đăng nhập tài khoản</h1>
          <p className="mt-1 text-sm text-slate-600">
            Đăng nhập để đặt hàng, theo dõi giao nhận và tra cứu thời hạn bảo hành.
          </p>
        </div>

        <Card className="p-6 space-y-4">
          {serverError && <ErrorBanner message={serverError} onDismiss={() => setServerError('')} />}

          <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-700">Email</label>
              <div className="relative">
                <Mail size={16} className="pointer-events-none absolute top-3 left-3 text-slate-400" />
                <input
                  type="email"
                  {...register('email', {
                    required: 'Vui lòng nhập email.',
                    pattern: { value: /^\S+@\S+\.\S+$/, message: 'Email không hợp lệ.' },
                  })}
                  placeholder="ban@example.org"
                  className="w-full rounded-xl border border-slate-300 py-2.5 pr-3 pl-9 text-sm focus:border-blue-500 focus:outline-none"
                />
              </div>
              {errors.email && <p className="mt-1 text-xs text-rose-600">{errors.email.message}</p>}
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-700">Mật khẩu</label>
              <div className="relative">
                <Lock size={16} className="pointer-events-none absolute top-3 left-3 text-slate-400" />
                <input
                  type="password"
                  {...register('password', {
                    required: 'Vui lòng nhập mật khẩu.',
                  })}
                  placeholder="Nhập mật khẩu"
                  className="w-full rounded-xl border border-slate-300 py-2.5 pr-3 pl-9 text-sm focus:border-blue-500 focus:outline-none"
                />
              </div>
              <p className="mt-1 text-xs text-slate-600">Bỏ khoảng trắng hai đầu. Nếu mật khẩu cũ có khoảng trắng ở đầu hoặc cuối, hãy nhập đúng như trước.</p>
              {errors.password && <p className="mt-1 text-xs text-rose-600">{errors.password.message}</p>}
            </div>

            <Button type="submit" className="w-full" size="lg" disabled={isSubmitting}>
              {isSubmitting ? 'Đang đăng nhập...' : 'Đăng nhập'}
            </Button>
          </form>

          {isModuleMockEnabled('auth') && (
            <div className="border-t border-slate-100 pt-4 space-y-2">
              <p className="text-xs font-semibold text-slate-500">Điền nhanh tài khoản thử (Mock):</p>
              <div className="grid gap-1.5">
                {DEMO_ACCOUNTS.map(acc => (
                  <button
                    key={acc.email}
                    type="button"
                    onClick={() => {
                      setValue('email', acc.email)
                      setValue('password', acc.password)
                    }}
                    className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-left text-xs font-medium text-slate-700 hover:border-blue-400 hover:bg-blue-50/60 cursor-pointer"
                  >
                    {acc.label}
                  </button>
                ))}
              </div>
            </div>
          )}

          <p className="text-center text-xs text-slate-600">
            Chưa có tài khoản?{' '}
            <Link to="/register" className="font-semibold text-blue-600 hover:underline">
              Đăng ký khách hàng mới
            </Link>
          </p>
        </Card>
      </div>
    </div>
  )
}
