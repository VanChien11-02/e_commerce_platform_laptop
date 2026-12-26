import { KeyRound, User as UserIcon } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { passwordRule, validateNewPassword } from '../../../shared/auth/password'
import { Badge, Button, Card, ErrorBanner, useToast } from '../../../shared/ui'
import { changeMyPassword, updateMyProfile } from '../api'
import type { ChangePasswordPayload, UpdateProfilePayload } from '../types'

export function ProfilePage() {
  const { user } = useAuth()
  const { toast } = useToast()
  const [profileErr, setProfileErr] = useState('')
  const [passErr, setPassErr] = useState('')

  const profileForm = useForm<UpdateProfilePayload>({
    values: {
      fullName: user?.fullName ?? '',
      phone: user?.phone ?? '',
      address: user?.address ?? '',
    },
  })

  const passForm = useForm<ChangePasswordPayload>({
    defaultValues: { currentPassword: '', newPassword: '', confirmPassword: '' },
  })

  if (!user) return null

  const onSaveProfile = async (values: UpdateProfilePayload) => {
    setProfileErr('')
    try {
      await updateMyProfile(user.id, values)
      toast('Đã cập nhật hồ sơ cá nhân. Địa chỉ mới sẽ được điền sẵn cho các đơn đặt sau.', 'success')
    } catch (err) {
      setProfileErr(normalizeApiError(err).message)
    }
  }

  const onChangePassword = async (values: ChangePasswordPayload) => {
    setPassErr('')
    try {
      await changeMyPassword(user.id, values.currentPassword, values.newPassword)
      passForm.reset()
      toast('Đổi mật khẩu thành công.', 'success')
    } catch (err) {
      setPassErr(normalizeApiError(err).message)
    }
  }

  return (
    <div className="container-app py-8 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-extrabold text-slate-900">Hồ sơ tài khoản</h1>
          <p className="mt-1 text-sm text-slate-600">
            Địa chỉ trong hồ sơ được điền sẵn khi đặt hàng và không làm thay đổi địa chỉ các đơn đã chốt trước đó.
          </p>
        </div>
        <Badge tone={user.role === 'ADMIN' ? 'blue' : 'emerald'}>{user.role}</Badge>
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="lg:col-span-7 p-6 space-y-4">
          <div className="flex items-center gap-2 border-b border-slate-100 pb-3">
            <UserIcon size={18} className="text-blue-600" />
            <h2 className="font-bold text-slate-900">Thông tin liên hệ &amp; địa chỉ mặc định</h2>
          </div>

          {profileErr && <ErrorBanner message={profileErr} onDismiss={() => setProfileErr('')} />}

          <form onSubmit={profileForm.handleSubmit(onSaveProfile)} className="space-y-4">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-500">Email đăng nhập</label>
              <input
                value={user.email}
                disabled
                className="w-full rounded-xl border border-slate-200 bg-slate-100 px-3 py-2.5 text-sm text-slate-500"
              />
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Họ và tên *</label>
                <input
                  {...profileForm.register('fullName', { required: 'Họ tên không được để trống.' })}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Số điện thoại *</label>
                <input
                  {...profileForm.register('phone', { required: 'Số điện thoại không được để trống.' })}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
                />
              </div>
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Địa chỉ giao hàng mặc định</label>
              <textarea
                rows={2}
                {...profileForm.register('address')}
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
            </div>

            <Button type="submit" disabled={profileForm.formState.isSubmitting}>
              Lưu thông tin hồ sơ
            </Button>
          </form>
        </Card>

        <Card className="lg:col-span-5 p-6 space-y-4 self-start">
          <div className="flex items-center gap-2 border-b border-slate-100 pb-3">
            <KeyRound size={18} className="text-blue-600" />
            <h2 className="font-bold text-slate-900">Đổi mật khẩu</h2>
          </div>

          {passErr && <ErrorBanner message={passErr} onDismiss={() => setPassErr('')} />}

          <form onSubmit={passForm.handleSubmit(onChangePassword)} className="space-y-4">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Mật khẩu hiện tại</label>
              <input
                type="password"
                {...passForm.register('currentPassword', { required: 'Vui lòng nhập mật khẩu hiện tại.' })}
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Mật khẩu mới</label>
              <input
                type="password"
                {...passForm.register('newPassword', {
                  required: 'Vui lòng nhập mật khẩu mới.',
                  validate: validateNewPassword,
                })}
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
              {!passForm.formState.errors.newPassword && <p className="mt-1 text-xs text-slate-600">{passwordRule}</p>}
              {passForm.formState.errors.newPassword && (
                <p className="mt-1 text-xs text-rose-600">{passForm.formState.errors.newPassword.message}</p>
              )}
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Xác nhận mật khẩu mới</label>
              <input
                type="password"
                {...passForm.register('confirmPassword', {
                  validate: val => val === passForm.watch('newPassword') || 'Mật khẩu xác nhận không khớp.',
                })}
                className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm focus:border-blue-500 focus:outline-none"
              />
              {passForm.formState.errors.confirmPassword && (
                <p className="mt-1 text-xs text-rose-600">{passForm.formState.errors.confirmPassword.message}</p>
              )}
            </div>
            <Button type="submit" variant="secondary" disabled={passForm.formState.isSubmitting}>
              Cập nhật mật khẩu
            </Button>
          </form>
        </Card>
      </div>
    </div>
  )
}
