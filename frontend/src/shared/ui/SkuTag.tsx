export function SkuTag({ sku, className = '' }: { sku: string; className?: string }) {
  return (
    <code className={`font-code rounded-md border border-slate-200 bg-slate-100 px-1.5 py-0.5 text-xs font-bold text-slate-800 ${className}`}>
      {sku}
    </code>
  )
}
