import { useQueryClient } from '@tanstack/react-query'
import { createContext, useContext, useEffect, useState, useSyncExternalStore, type ReactNode } from 'react'
import { loginRequest, registerRequest } from '../../features/auth/api'
import { demoProfile } from '../../features/user/api'
import type { UserProfile, UserRole } from '../../features/user/types'
import { isModuleMockEnabled } from '../api/featureFlags'
import { mockStore } from '../mock/mockStore'
import { useStoreVersion } from '../mock/useMockStore'
import { session } from './session'

const DEMO_USER_KEY = 'laptopstore_demo_user_id_v1'

interface AuthContextValue {
  user: UserProfile | null
  initializing: boolean
  role: UserRole | null
  login: (email: string, password: string) => Promise<UserProfile>
  register: typeof registerRequest
  logout: () => Promise<void>
  switchDemoAccount: (userId: number | null) => void
  updateProfile: (user: UserProfile) => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

function readDemoId() {
  const raw = localStorage.getItem(DEMO_USER_KEY)
  return raw === 'null' ? null : Number(raw) || 1
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const demo = isModuleMockEnabled('auth')
  const cache = useQueryClient()
  useStoreVersion()
  const [demoId, setDemoId] = useState(() => demo ? readDemoId() : null)
  const real = useSyncExternalStore(session.subscribe, session.snapshot)

  useEffect(() => {
    try { localStorage.removeItem('laptopstore_jwt_v1') } catch { /* Storage unavailable */ }
    if (demo) return
    const unsubscribe = session.onIdentityChange(() => cache.clear())
    window.addEventListener('storage', session.syncTabs)
    window.addEventListener('pageshow', session.syncTabs)
    void session.bootstrap()
    return () => {
      unsubscribe()
      window.removeEventListener('storage', session.syncTabs)
      window.removeEventListener('pageshow', session.syncTabs)
    }
  }, [cache, demo])

  function switchDemoAccount(id: number | null) {
    if (!demo) return
    cache.clear()
    setDemoId(id)
    localStorage.setItem(DEMO_USER_KEY, String(id))
  }

  const account = demo && mockStore.getState().users.find(u => u.id === demoId && !u.deletedAt)
  const user = demo ? (account ? demoProfile(account) : null) : real.user
  const initializing = !demo && real.initializing

  return (
    <AuthContext.Provider value={{
      user,
      initializing,
      role: user?.role ?? null,
      login: async (email, password) => {
        const profile = await loginRequest({ email, password })
        switchDemoAccount(profile.id)
        return profile
      },
      register: async input => {
        const profile = await registerRequest(input)
        switchDemoAccount(profile.id)
        return profile
      },
      logout: async () => demo ? switchDemoAccount(null) : session.logout(),
      switchDemoAccount,
      updateProfile: profile => { if (!demo) session.updateProfile(profile) },
    }}>
      {initializing ? <p role="status" className="p-10 text-center">Đang kiểm tra phiên đăng nhập…</p> : children}
    </AuthContext.Provider>
  )
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth phải được gọi bên trong AuthProvider')
  return ctx
}
