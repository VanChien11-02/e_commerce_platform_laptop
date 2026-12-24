import { OrderStatusPill } from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import type { OrderStatusHistory } from '../types'

export function OrderTimeline({ history }: { history: OrderStatusHistory[] }) {
  return (
    <ol className="relative space-y-4 border-l-2 border-slate-200 pl-5">
      {history.map(step => (
        <li key={step.id} className="relative">
          <span className="absolute -left-[25px] top-1 h-3 w-3 rounded-full border-2 border-white bg-blue-600 shadow-xs" />
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <OrderStatusPill status={step.toStatus} />
            <span className="font-semibold text-slate-800">{step.actorName}</span>
            <span className="text-slate-400">· {formatDateTimeVN(step.createdAt)}</span>
          </div>
          <p className="mt-1 text-xs text-slate-600">{step.note}</p>
        </li>
      ))}
    </ol>
  )
}
