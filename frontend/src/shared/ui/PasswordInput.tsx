import { Eye, EyeOff, Lock } from 'lucide-react'
import { useId, useState, type ComponentProps } from 'react'

type PasswordInputProps = Omit<ComponentProps<'input'>, 'type' | 'id'> & {
  label: string
  toggleLabel: string
  showLock?: boolean
  error?: string
}

export function PasswordInput({ label, toggleLabel, showLock, error, ...input }: PasswordInputProps) {
  const id = useId()
  const [visible, setVisible] = useState(false)
  const Icon = visible ? EyeOff : Eye
  return (
    <>
      <label htmlFor={id} className="mb-1.5 block text-xs font-semibold text-slate-700">{label}</label>
      <div className="relative">
        {showLock && <Lock aria-hidden="true" size={16} className="pointer-events-none absolute top-3 left-3 text-slate-400" />}
        <input
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? id + '-error' : undefined}
          {...input}
          id={id}
          type={visible ? 'text' : 'password'}
          className={`w-full rounded-xl border border-slate-300 py-2.5 pr-11 ${showLock ? 'pl-9' : 'pl-3'} text-sm focus:border-blue-500 focus:outline-none`}
        />
        <button
          type="button"
          aria-controls={id}
          aria-label={`${visible ? 'Ẩn' : 'Hiện'} ${toggleLabel}`}
          onClick={() => setVisible(current => !current)}
          className="absolute inset-y-0 right-0 grid w-11 cursor-pointer place-items-center rounded-xl text-slate-500 hover:text-blue-600 focus-visible:outline-2 focus-visible:outline-blue-600"
        >
          <Icon size={18} aria-hidden="true" />
        </button>
      </div>
      {error && <p id={id + '-error'} role="alert" className="mt-1 text-xs text-rose-600">{error}</p>}
    </>
  )
}
