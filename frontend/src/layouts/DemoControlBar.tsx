import { Clock, RotateCcw, SlidersHorizontal, UserCheck, X } from 'lucide-react'
import { useState } from 'react'
import { isModuleMockEnabled } from '../shared/api/featureFlags'
import { useAuth } from '../shared/auth/AuthContext'
import { mockStore } from '../shared/mock/mockStore'
import { useVnClockPreset } from '../shared/mock/useMockStore'
import { useToast } from '../shared/ui'
import { formatVnClockLabel, isQrWindowOpen, setSimulatedClock, type VnClockPreset } from '../shared/utils/vnClock'

const CLOCK_OPTIONS: Array<{ value: VnClockPreset; label: string }> = [
  { value: '10:00', label: '10:00 (Mở QR)' },
  { value: '20:31', label: '20:31 (Ngoài giờ QR)' },
  { value: '10:31', label: '10:31 (Quá hạn 30p)' },
  { value: 'REAL', label: 'Giờ thực tế' },
]

export function DemoControlBar() {
  const [open, setOpen] = useState(false)
  const { user, switchDemoAccount } = useAuth()
  const preset = useVnClockPreset()
  const { toast } = useToast()

  if (!isModuleMockEnabled('auth')) return null

  const qrOpen = isQrWindowOpen()
  const users = mockStore.getState().users.filter(u => !u.deletedAt)

  const handleReset = () => {
    mockStore.reset()
    setSimulatedClock('10:00')
    switchDemoAccount(1)
    toast('Đã khôi phục dữ liệu mẫu chuẩn (A32 còn 1, A16 còn 2, giờ 10:00 VN).', 'success')
  }

  return (
    <div className="fixed right-4 bottom-4 z-50">
      {!open ? (
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="inline-flex items-center gap-2 rounded-full border border-slate-700 bg-[#081224]/95 px-3.5 py-2 text-xs font-semibold text-white shadow-lg backdrop-blur-xs hover:border-sky-400 cursor-pointer"
        >
          <SlidersHorizontal size={14} className="text-sky-400" />
          <span>Demo: {user ? (user.role === 'ADMIN' ? 'Admin' : user.fullName) : 'Khách vãng lai'}</span>
          <span className="font-code text-sky-300">· {formatVnClockLabel()}</span>
        </button>
      ) : (
        <div className="w-80 rounded-2xl border border-slate-700 bg-[#081224] p-4 text-xs text-slate-200 shadow-2xl">
          <div className="flex items-center justify-between border-b border-slate-800 pb-2.5">
            <span className="font-bold text-white">Thanh điều khiển Demo (Mock)</span>
            <button type="button" onClick={() => setOpen(false)} className="text-slate-400 hover:text-white cursor-pointer">
              <X size={16} />
            </button>
          </div>

          <div className="mt-3 space-y-2">
            <div className="flex items-center gap-1.5 font-semibold text-sky-300">
              <UserCheck size={14} /> Vai trò đang xem
            </div>
            <div className="grid grid-cols-2 gap-1.5">
              <button
                type="button"
                onClick={() => switchDemoAccount(null)}
                className={`rounded-lg border px-2.5 py-1.5 text-left cursor-pointer ${
                  user === null ? 'border-sky-400 bg-blue-600 text-white font-semibold' : 'border-slate-700 bg-slate-900 hover:border-slate-500'
                }`}
              >
                Khách vãng lai
              </button>
              {users.slice(0, 3).map(u => (
                <button
                  key={u.id}
                  type="button"
                  onClick={() => switchDemoAccount(u.id)}
                  className={`rounded-lg border px-2.5 py-1.5 text-left truncate cursor-pointer ${
                    user?.id === u.id ? 'border-sky-400 bg-blue-600 text-white font-semibold' : 'border-slate-700 bg-slate-900 hover:border-slate-500'
                  }`}
                >
                  {u.role === 'ADMIN' ? 'Admin' : u.fullName}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-3 space-y-2">
            <div className="flex items-center justify-between">
              <span className="flex items-center gap-1.5 font-semibold text-sky-300">
                <Clock size={14} /> Giờ hệ thống (VN)
              </span>
              <span className={`font-semibold ${qrOpen ? 'text-emerald-400' : 'text-amber-400'}`}>
                {qrOpen ? 'QR Đang mở' : 'Ngoài giờ QR'}
              </span>
            </div>
            <div className="grid grid-cols-2 gap-1.5">
              {CLOCK_OPTIONS.map(opt => (
                <button
                  key={opt.value}
                  type="button"
                  onClick={() => setSimulatedClock(opt.value)}
                  className={`rounded-lg border px-2 py-1.5 text-left cursor-pointer ${
                    preset === opt.value ? 'border-sky-400 bg-blue-600 text-white font-semibold' : 'border-slate-700 bg-slate-900 hover:border-slate-500'
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-3 border-t border-slate-800 pt-3">
            <button
              type="button"
              onClick={handleReset}
              className="flex w-full items-center justify-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 py-2 font-semibold text-slate-200 hover:border-sky-400 hover:text-white cursor-pointer"
            >
              <RotateCcw size={13} /> Khôi phục dữ liệu mẫu bảo vệ
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
