import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react'
import { isModuleMockEnabled } from '../api/featureFlags'
import { httpClient, setAuthToken } from '../api/httpClient'
import { mockStore } from '../mock/mockStore'
import { useStoreVersion } from '../mock/useMockStore'
import type { User, UserRole } from '../mock/types'

const DEMO_USER_KEY = 'laptopstore_demo_user_id_v1'
const TOKEN_KEY = 'laptopstore_jwt_v1'

interface AuthContextValue {
  user: User | null
  role: UserRole | null
  login: (email: string, password: string) => Promise<User>
  register: (input: { email: string; password: string; fullName: string; phone: string; address?: string }) => Promise<User>
  logout: () => void
  switchDemoAccount: (userId: number | null) => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

function readSavedDemoUserId(): number | null {
  if (typeof localStorage === 'undefined') return 1
  const raw = localStorage.getItem(DEMO_USER_KEY)
  if (raw === 'null') return null
  if (!raw) return 1 // Mặc định mở web ở Khách A để thử nhanh hành trình
  const parsed = Number(raw)
  return Number.isFinite(parsed) ? parsed : 1
}

export function AuthProvider({ children }: { children: ReactNode }) {
  useStoreVersion()
  const useMock = isModuleMockEnabled('auth')
  const [userId, setUserId] = useState<number | null>(() => (useMock ? readSavedDemoUserId() : null))
  const [realUser, setRealUser] = useState<User | null>(null)

  useEffect(() => {
    if (!useMock && typeof localStorage !== 'undefined') {
      const savedToken = localStorage.getItem(TOKEN_KEY)
      if (savedToken) {
        setAuthToken(savedToken)
        void httpClient
          .get<User>('/users/me')
          .then(res => setRealUser(res.data))
          .catch(() => {
            setAuthToken(null)
            localStorage.removeItem(TOKEN_KEY)
          })
      }
    }
  }, [useMock])

  const user = useMock
    ? userId !== null
      ? mockStore.getState().users.find(u => u.id === userId && u.active) ?? null
      : null
    : realUser

  const persistDemoId = useCallback((id: number | null) => {
    setUserId(id)
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(DEMO_USER_KEY, id === null ? 'null' : String(id))
    }
  }, [])

  const login = useCallback(
    async (email: string, password: string): Promise<User> => {
      if (useMock) {
        const logged = mockStore.login(email, password)
        persistDemoId(logged.id)
        return logged
      }
      // TV1 cập nhật DTO phản hồi JWT khi hoàn thiện backend /api/v1/auth/login
      const res = await httpClient.post<{ accessToken: string; user: User }>('/auth/login', { email, password })
      setAuthToken(res.data.accessToken)
      if (typeof localStorage !== 'undefined') localStorage.setItem(TOKEN_KEY, res.data.accessToken)
      setRealUser(res.data.user)
      return res.data.user
    },
    [useMock, persistDemoId],
  )

  const register = useCallback(
    async (input: { email: string; password: string; fullName: string; phone: string; address?: string }): Promise<User> => {
      if (useMock) {
        const created = mockStore.register(input)
        persistDemoId(created.id)
        return created
      }
      const res = await httpClient.post<{ accessToken: string; user: User }>('/auth/register', input)
      setAuthToken(res.data.accessToken)
      if (typeof localStorage !== 'undefined') localStorage.setItem(TOKEN_KEY, res.data.accessToken)
      setRealUser(res.data.user)
      return res.data.user
    },
    [useMock, persistDemoId],
  )

  const logout = useCallback(() => {
    if (useMock) {
      persistDemoId(null)
    } else {
      setAuthToken(null)
      if (typeof localStorage !== 'undefined') localStorage.removeItem(TOKEN_KEY)
      setRealUser(null)
    }
  }, [useMock, persistDemoId])

  const switchDemoAccount = useCallback(
    (id: number | null) => {
      if (!useMock) return
      persistDemoId(id)
    },
    [useMock, persistDemoId],
  )

  return (
    <AuthContext.Provider
      value={{
        user,
        role: user?.role ?? null,
        login,
        register,
        logout,
        switchDemoAccount,
      }}
    >
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth phải được gọi bên trong AuthProvider')
  }
  return ctx
}
