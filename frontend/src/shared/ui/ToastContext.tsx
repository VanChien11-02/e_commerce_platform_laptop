import { createContext, useCallback, useContext, useState, type ReactNode } from 'react'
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

  const toast = useCallback((message: string, tone: ToastTone = 'info') => {
    const id = Date.now() + Math.random()
    setItems(prev => [...prev, { id, tone, message }])
    setTimeout(() => {
      setItems(prev => prev.filter(t => t.id !== id))
    }, 3600)
  }, [])

  return (
    <ToastContext.Provider value={{ toast }}>
      {children}
      <div className="pointer-events-none fixed right-4 bottom-16 z-[60] flex max-w-sm flex-col gap-2">
        {items.map(item => (
          <div
            key={item.id}
            className={`pointer-events-auto flex items-start gap-2.5 rounded-xl border px-4 py-3 text-sm shadow-lg ${
              item.tone === 'success'
                ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
                : item.tone === 'error'
                  ? 'border-rose-200 bg-rose-50 text-rose-900'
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
            <span className="flex-1 font-medium">{item.message}</span>
            <button
              type="button"
              onClick={() => setItems(prev => prev.filter(t => t.id !== item.id))}
              className="text-slate-400 hover:text-slate-700 cursor-pointer"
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
