export function ProductGridSkeleton({
  count = 6,
  label = 'Đang tải danh sách laptop...',
}: {
  count?: number
  label?: string
}) {
  return (
    <div role="status" aria-live="polite" className="space-y-4">
      <span className="sr-only">{label}</span>
      <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3" aria-hidden="true">
        {Array.from({ length: count }).map((_, index) => (
          <div
            key={index}
            className="flex flex-col justify-between rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
          >
            <div>
              <div className="mb-3 flex items-center justify-between gap-2">
                <div className="ui-skeleton h-5 w-24 rounded-md" />
                <div className="ui-skeleton h-5 w-20 rounded-full" />
              </div>
              <div className="ui-skeleton mb-3 aspect-[16/10] w-full rounded-xl" />
              <div className="ui-skeleton h-5 w-3/4 rounded-md" />
              <div className="ui-skeleton mt-2 h-3.5 w-1/2 rounded-md" />
              <div className="mt-3 grid grid-cols-2 gap-3 border-t border-slate-100 pt-3">
                <div className="ui-skeleton h-8 rounded-md" />
                <div className="ui-skeleton h-8 rounded-md" />
                <div className="ui-skeleton h-8 rounded-md" />
                <div className="ui-skeleton h-8 rounded-md" />
              </div>
            </div>
            <div className="mt-4 flex items-end justify-between border-t border-slate-100 pt-3">
              <div className="ui-skeleton h-7 w-28 rounded-md" />
              <div className="ui-skeleton h-8 w-24 rounded-lg" />
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}

export function DetailSkeleton({ label = 'Đang tải thông tin laptop...' }: { label?: string }) {
  return (
    <div role="status" aria-live="polite" className="container-app space-y-6 py-8">
      <span className="sr-only">{label}</span>
      <div className="ui-skeleton h-5 w-64 rounded-md" aria-hidden="true" />
      <div className="grid gap-6 lg:grid-cols-12" aria-hidden="true">
        <div className="space-y-4 lg:col-span-5">
          <div className="rounded-2xl border border-slate-200 bg-white p-4">
            <div className="ui-skeleton aspect-[16/10] w-full rounded-xl" />
            <div className="mt-3 flex gap-2">
              <div className="ui-skeleton h-14 w-22 rounded-lg" />
              <div className="ui-skeleton h-14 w-22 rounded-lg" />
            </div>
          </div>
        </div>
        <div className="space-y-4 lg:col-span-7">
          <div className="space-y-5 rounded-2xl border border-slate-200 bg-white p-6">
            <div className="space-y-2.5">
              <div className="flex gap-2">
                <div className="ui-skeleton h-5 w-16 rounded-full" />
                <div className="ui-skeleton h-5 w-20 rounded-full" />
              </div>
              <div className="ui-skeleton h-8 w-3/4 rounded-lg" />
              <div className="ui-skeleton h-9 w-48 rounded-lg" />
            </div>
            <div className="grid gap-2.5 sm:grid-cols-2">
              <div className="ui-skeleton h-24 rounded-xl" />
              <div className="ui-skeleton h-24 rounded-xl" />
            </div>
            <div className="ui-skeleton h-16 w-full rounded-xl" />
            <div className="ui-skeleton h-12 w-full rounded-xl" />
          </div>
        </div>
      </div>
    </div>
  )
}

export function ListSkeleton({ rows = 3, label = 'Đang tải dữ liệu…' }: { rows?: number; label?: string }) {
  return (
    <div role="status" aria-live="polite" className="space-y-3">
      <span className="sr-only">{label}</span>
      {Array.from({ length: rows }).map((_, index) => (
        <div
          key={index}
          aria-hidden="true"
          className="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center sm:justify-between"
        >
          <div className="space-y-2 flex-1">
            <div className="ui-skeleton h-5 w-48 rounded-md" />
            <div className="ui-skeleton h-3.5 w-72 max-w-full rounded-md" />
          </div>
          <div className="ui-skeleton h-8 w-28 rounded-lg" />
        </div>
      ))}
    </div>
  )
}

export function DashboardSkeleton({ label = 'Đang tải số liệu vận hành...' }: { label?: string }) {
  return (
    <div role="status" aria-live="polite" className="space-y-6">
      <span className="sr-only">{label}</span>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4" aria-hidden="true">
        {Array.from({ length: 4 }).map((_, index) => (
          <div key={index} className="space-y-2 rounded-2xl border border-slate-200 bg-white p-4">
            <div className="ui-skeleton h-4 w-32 rounded-md" />
            <div className="ui-skeleton h-8 w-20 rounded-md" />
            <div className="ui-skeleton h-3 w-40 rounded-md" />
          </div>
        ))}
      </div>
      <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5" aria-hidden="true">
        <div className="ui-skeleton h-5 w-64 rounded-md" />
        <div className="ui-skeleton h-56 w-full rounded-xl" />
      </div>
    </div>
  )
}
