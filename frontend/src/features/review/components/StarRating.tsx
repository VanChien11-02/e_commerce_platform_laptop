import { Star } from 'lucide-react'

export function StarRating({
  value,
  onChange,
  size = 16,
}: {
  value: number
  onChange?: (next: number) => void
  size?: number
}) {
  return (
    <div className="inline-flex items-center gap-0.5">
      {[1, 2, 3, 4, 5].map(n => {
        const filled = n <= value
        if (!onChange) {
          return (
            <Star
              key={n}
              size={size}
              className={filled ? 'fill-amber-400 text-amber-400' : 'text-slate-300'}
            />
          )
        }
        return (
          <button
            key={n}
            type="button"
            onClick={() => onChange(n)}
            className="p-0.5 cursor-pointer"
            aria-label={`${n} sao`}
          >
            <Star size={size} className={filled ? 'fill-amber-400 text-amber-400' : 'text-slate-300 hover:text-amber-300'} />
          </button>
        )
      })}
    </div>
  )
}
