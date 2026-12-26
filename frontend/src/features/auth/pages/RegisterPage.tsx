import { UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { passwordRule, validateNewPassword } from '../../../shared/auth/password'
import { Button, Card, ErrorBanner, useToast } from '../../../shared/ui'
import type { RegisterPayload } from '../types'

export function RegisterPage() {
  const { register: registerAccount } = useAuth()
  const { toast } = useToast()
  const navigate = useNavigate()
  const [serverError, setServerError] = useState('')
  const {
    register,
    handleSubmit,
    watch,
    formState: { errors, isSubmitting },
  } = useForm<RegisterPayload>()

  const password = watch('password')

  const onSubmit = async (values: RegisterPayload) => {
    setServerError('')
    try {
      await registerAccount({
        email: values.email,
        password: values.password,
        fullName: values.fullName,
        phone: values.phone,
        address: values.address,
      })
      toast('Đăng ký thành công! Tài khoản khách hàng đã sẵn sàng.', 'success')
      navigate('/', { replace: true })
    } catch (err) {
      setServerError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="container-app py-10">
      <div className="mx-auto max-w-lg space-y-5">
        <div className="text-center">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-md shadow-blue-600/25">
            <UserPlus size={22} />
          </div>
          <h1 className="mt-4 text-2xl font-extrabold text-slate-900">Đăng ký tài khoản khách hàng</h1>
          <p className="mt-1 text-sm text-slate-600">
            Đăng ký công khai chỉ tạo tài khoản khách hàng (<code className="font-code text-xs">CUSTOMER</code>).
          </p>
        </div>

        <Card className="p-6 space-y-4">
          {serverError && <ErrorBanner message={serverError} onDismiss={() => setServerError('')} />}

          <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="mb-1.5 block text-xs font-semibold text-slate-700">Họ và tên *</label>
                <input
                  {...register('fullName', { required: 'Vui lòng nhập họ tên.' })}
                  placeholder="Nguyễn Minh C"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
                {errors.fullName && <p className="mt-1 text-xs text-rose-600">{errors.fullName.message}</p>}
              </div>
              <div>
                <label className="mb-1.5 block text-xs font-semibold text-slate-700">Số điện thoại *</label>
                <input
                  {...register('phone', {
                    required: 'Vui lòng nhập số điện thoại.',
                    minLength: { value: 9, message: 'Số điện thoại tối thiểu 9 chữ số.' },
                  })}
                  placeholder="0909111222"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
                {errors.phone && <p className="mt-1 text-xs text-rose-600">{errors.phone.message}</p>}
              </div>
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-700">Email *</label>
              <input
                type="email"
                {...register('email', {
                  required: 'Vui lòng nhập email.',
                  pattern: { value: /^\S+@\S+\.\S+$/, message: 'Email không hợp lệ.' },
                })}
                placeholder="khachhang@email.vn"
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
              {errors.email && <p className="mt-1 text-xs text-rose-600">{errors.email.message}</p>}
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-700">Địa chỉ mặc định (tùy chọn)</label>
              <input
                {...register('address')}
                placeholder="Số nhà, đường, phường/xã, quận/huyện, tỉnh/thành"
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="mb-1.5 block text-xs font-semibold text-slate-700">Mật khẩu *</label>
                <input
                  type="password"
                  {...register('password', {
                    required: 'Vui lòng nhập mật khẩu.',
                    validate: validateNewPassword,
                  })}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
                {!errors.password && <p className="mt-1 text-xs text-slate-600">{passwordRule}</p>}
                {errors.password && <p className="mt-1 text-xs text-rose-600">{errors.password.message}</p>}
              </div>
              <div>
                <label className="mb-1.5 block text-xs font-semibold text-slate-700">Nhập lại mật khẩu *</label>
                <input
                  type="password"
                  {...register('confirmPassword', {
                    required: 'Vui lòng xác nhận mật khẩu.',
                    validate: val => val === password || 'Mật khẩu nhập lại chưa khớp.',
                  })}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
                {errors.confirmPassword && <p className="mt-1 text-xs text-rose-600">{errors.confirmPassword.message}</p>}
              </div>
            </div>

            <Button type="submit" className="w-full" size="lg" disabled={isSubmitting}>
              {isSubmitting ? 'Đang tạo tài khoản...' : 'Tạo tài khoản'}
            </Button>
          </form>

          <p className="text-center text-xs text-slate-600">
            Đã có tài khoản?{' '}
            <Link to="/login" className="font-semibold text-blue-600 hover:underline">
              Đăng nhập ngay
            </Link>
          </p>
        </Card>
      </div>
    </div>
  )
}
