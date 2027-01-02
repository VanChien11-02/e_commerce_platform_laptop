import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { CheckCircle2, AlertCircle, Info, X } from 'lucide-react'

type ToastTone = 'success' | 'error' | 'info'

interface ToastItem {
  id: number
  tone: ToastTone
  message: string
}

interface ToastContextValue {
  toast: (message: string, tone?: ToastTone) => void
}

const ToastContext = createContext<ToastContextValue>({ toast: () => {} })

export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<ToastItem[]>([])
  const timers = useRef<Map<number, number>>(new Map())

  const dismiss = useCallback((id: number) => {
    const timer = timers.current.get(id)
    if (timer !== undefined) {
      window.clearTimeout(timer)
      timers.current.delete(id)
    }
    setItems(prev => prev.filter(t => t.id !== id))
  }, [])

  const toast = useCallback((message: string, tone: ToastTone = 'info') => {
    const id = Date.now() + Math.random()
    setItems(prev => [...prev.slice(-3), { id, tone, message }])
    const timer = window.setTimeout(() => {
      timers.current.delete(id)
      setItems(prev => prev.filter(t => t.id !== id))
    }, 3800)
    timers.current.set(id, timer)
  }, [])

  useEffect(() => {
    const activeTimers = timers.current
    return () => {
      activeTimers.forEach(timer => window.clearTimeout(timer))
      activeTimers.clear()
    }
  }, [])

  return (
    <ToastContext.Provider value={{ toast }}>
      {children}
      <div
        role="status"
        aria-live="polite"
        className="pointer-events-none fixed top-[calc(var(--store-header,68px)+12px)] right-4 z-[60] flex w-[min(calc(100vw-2rem),24rem)] flex-col gap-2"
      >
        {items.map(item => (
          <div
            key={item.id}
            className={`ui-toast-enter pointer-events-auto flex items-start gap-2.5 rounded-xl border px-4 py-3 text-sm shadow-lg ${
              item.tone === 'success'
                ? 'border-emerald-200 bg-emerald-50 text-emerald-950'
                : item.tone === 'error'
                  ? 'border-rose-200 bg-rose-50 text-rose-950'
                  : 'border-blue-200 bg-white text-slate-900'
            }`}
          >
            {item.tone === 'success' ? (
              <CheckCircle2 size={18} className="mt-0.5 shrink-0 text-emerald-600" />
            ) : item.tone === 'error' ? (
              <AlertCircle size={18} className="mt-0.5 shrink-0 text-rose-600" />
            ) : (
              <Info size={18} className="mt-0.5 shrink-0 text-blue-600" />
            )}
            <span className="flex-1 font-medium leading-snug">{item.message}</span>
            <button
              type="button"
              aria-label="Đóng thông báo"
              onClick={() => dismiss(item.id)}
              className="rounded-md p-0.5 text-slate-500 transition hover:bg-black/5 hover:text-slate-800 cursor-pointer"
            >
              <X size={15} />
            </button>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast() {
  return useContext(ToastContext)
}
