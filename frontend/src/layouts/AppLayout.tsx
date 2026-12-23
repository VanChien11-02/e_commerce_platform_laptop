import { useQuery } from '@tanstack/react-query'
import { Laptop, RefreshCw } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { httpClient } from '../shared/api/httpClient'

function ApiStatus() {
  const { data, isFetching, refetch } = useQuery({
    queryKey: ['health'],
    queryFn: async () => (await httpClient.get<{ status: string }>('/health')).data,
    retry: false,
  })
  const online = data?.status === 'UP'
  return (
    <button className="inline-flex cursor-pointer items-center gap-2 text-xs font-medium text-slate-600"
      onClick={() => void refetch()} disabled={isFetching} title="Kiểm tra lại API">
      <span className={`size-2 rounded-full ${isFetching ? 'bg-slate-400' : online ? 'bg-emerald-500' : 'bg-amber-500'}`} />
      {isFetching ? 'Đang kiểm tra' : online ? 'API đã kết nối' : 'API ngoại tuyến'}
      <RefreshCw size={14} className={isFetching ? 'animate-spin' : ''} />
    </button>
  )
}

export function AppLayout() {
  const admin = useLocation().pathname.startsWith('/admin')
  return (
    <>
      <header className="border-b border-slate-200 bg-white">
        <div className="container-app flex flex-wrap items-center justify-between gap-4 py-5">
          <Link to="/" className="flex items-center gap-2.5 text-xl font-bold tracking-tight">
            <span className="rounded-xl bg-blue-700 p-2 text-white"><Laptop size={23} /></span>
            Laptop Store
          </Link>
          <nav aria-label="Khu vực" className="order-last flex w-full gap-1 rounded-xl bg-slate-100 p-1 sm:order-none sm:w-auto">
            <NavLink to="/" end className={admin ? 'tab' : 'tab current'}>Cửa hàng</NavLink>
            <NavLink to="/admin" className={admin ? 'tab current' : 'tab'}>Quản trị</NavLink>
          </nav>
          <ApiStatus />
        </div>
      </header>
      <main className="container-app py-7 sm:py-10"><Outlet /></main>
    </>
  )
}
