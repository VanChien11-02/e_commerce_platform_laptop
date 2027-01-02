import { ArrowUpRight, Scale } from 'lucide-react'
import { Link } from 'react-router-dom'
import type { ProductComparison } from '../types'
import { MarkdownText } from './MarkdownText'

interface AiComparisonTableProps {
  comparison: ProductComparison
  onNavigate?: () => void
}

export function AiComparisonTable({ comparison, onNavigate }: AiComparisonTableProps) {
  if (!comparison.products.length) return null

  return (
    <div className="overflow-hidden rounded-xl border border-blue-200/80 bg-white shadow-xs">
      <div className="flex items-center gap-2 border-b border-slate-100 bg-slate-900 px-3 py-2 text-white">
        <Scale size={14} className="shrink-0 text-sky-400" />
        <span className="truncate text-xs font-bold">{comparison.title}</span>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[320px] border-collapse text-left text-[11px]">
          <thead>
            <tr className="border-b border-slate-200 bg-slate-50">
              <th className="px-2.5 py-2 font-bold text-slate-600">Tiêu chí</th>
              {comparison.products.map(product => (
                <th key={product.variantId} className="px-2.5 py-2 font-extrabold text-slate-900">
                  <div className="leading-tight">{product.name}</div>
                  <div className="font-code text-[10px] font-semibold text-blue-600">{product.sku}</div>
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {comparison.rows.map(row => (
              <tr key={row.criterion}>
                <td className="whitespace-nowrap bg-slate-50/50 px-2.5 py-1.5 font-semibold text-slate-600">
                  {row.criterion}
                </td>
                {row.values.map((val, idx) => {
                  const isWinner = row.winnerIndex === idx
                  return (
                    <td
                      key={idx}
                      className={`px-2.5 py-1.5 ${
                        isWinner ? 'bg-emerald-50/70 font-bold text-emerald-800' : 'text-slate-700'
                      }`}
                    >
                      {val}
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="space-y-2 border-t border-slate-100 bg-blue-50/50 px-3 py-2.5">
        <div className="text-[11px] text-slate-700">
          <MarkdownText content={comparison.verdict} />
        </div>
        <div className="flex flex-wrap gap-1.5">
          {comparison.products.map(product => (
            <Link
              key={product.variantId}
              to={product.productUrl}
              onClick={onNavigate}
              className="inline-flex items-center gap-1 rounded-lg border border-blue-200 bg-white px-2.5 py-1 text-[11px] font-semibold text-blue-700 transition hover:bg-blue-600 hover:text-white"
            >
              <span>Xem {product.sku}</span>
              <ArrowUpRight size={11} />
            </Link>
          ))}
        </div>
      </div>
    </div>
  )
}
