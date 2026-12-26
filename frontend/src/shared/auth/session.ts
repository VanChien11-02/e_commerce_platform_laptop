import axios, { type AxiosInstance, type AxiosRequestConfig } from 'axios'
import type { AuthResponse } from '../../features/auth/types'
import type { UserProfile } from '../../features/user/types'

const markerKey = 'laptopstore_session_change_v1'

function readMarker() {
  try {
    return localStorage.getItem(markerKey)
  } catch {
    return null
  }
}

type State = { initializing: boolean; user: UserProfile | null }
type Listener = () => void

export class BrowserSession {
  private state: State = { initializing: true, user: null }
  private token: string | null = null
  private version = 0
  private marker = readMarker()
  private listeners = new Set<Listener>()
  private identityListeners = new Set<Listener>()
  private refreshing?: Promise<void>
  private queue: Promise<unknown> = Promise.resolve()
  private csrfReady = false

  constructor(private api: AxiosInstance) {}

  snapshot = () => this.state
  subscribe = (listener: Listener) => {
    this.listeners.add(listener)
    return () => { this.listeners.delete(listener) }
  }

  onIdentityChange(listener: Listener) {
    this.identityListeners.add(listener)
    return () => { this.identityListeners.delete(listener) }
  }

  private update(user: UserProfile | null) {
    this.state = { initializing: false, user }
    this.listeners.forEach(fn => fn())
  }

  private replace(auth?: AuthResponse) {
    this.version++
    this.refreshing = undefined
    this.token = auth?.accessToken ?? null
    this.identityListeners.forEach(fn => fn())
    this.update(auth?.user ?? null)
  }

  // Only a change marker is shared. A tab never adopts another user's token or cache.
  private publish(status: 'in' | 'out') {
    try {
      const marker = status + ':' + crypto.randomUUID()
      localStorage.setItem(markerKey, marker)
      this.marker = marker
    } catch {
      // Storage can be disabled. Server-side revocation and the refresh identity check still apply.
    }
  }

  syncTabs = () => {
    const marker = readMarker()
    if (this.marker !== marker) {
      this.marker = marker
      this.replace()
    }
  }

  private check(version: number) {
    this.syncTabs()
    if (version !== this.version) throw new Error('Phiên đã thay đổi. Vui lòng đăng nhập lại.')
  }

  private needsCsrf() {
    return !this.csrfReady || (typeof document !== 'undefined' && !/(?:^|;\s*)XSRF-TOKEN=/.test(document.cookie))
  }

  // Check before sending queued cookie operations as well as before accepting their results.
  private async locked<T>(version: number, run: () => Promise<T>): Promise<T> {
    const task = async () => {
      this.check(version)
      if (this.needsCsrf()) {
        await this.api.request({ url: '/health' })
        this.csrfReady = true
        this.check(version)
      }
      // Axios reads the latest same-origin XSRF-TOKEN cookie at dispatch, including after rotation.
      try {
        return await run()
      } catch (error) {
        if (axios.isAxiosError(error) && error.response?.data?.code === 'CSRF_INVALID') this.csrfReady = false
        throw error
      }
    }
    if (globalThis.navigator?.locks) return await navigator.locks.request('laptopstore-auth', task)
    const result = this.queue.then(task)
    this.queue = result.catch(() => {})
    return result
  }

  async bootstrap() {
    if (!this.state.initializing) return
    if (this.marker?.startsWith('out:')) return this.replace()
    await this.refresh().catch(() => {}) // Missing or expired refresh cookie is an anonymous visit.
  }

  private refresh() {
    if (this.refreshing) return this.refreshing
    const version = this.version
    this.refreshing = this.locked(version, async () => {
      const { data } = await this.api.request<AuthResponse>({ method: 'post', url: '/auth/refresh' })
      this.check(version)
      if (this.state.user && this.state.user.id !== data.user.id) {
        throw new Error('Tài khoản đã thay đổi. Vui lòng đăng nhập lại.')
      }
      this.token = data.accessToken
      this.update(data.user)
    }).catch(error => {
      if (version === this.version) this.replace()
      throw error
    }).finally(() => {
      if (version === this.version) this.refreshing = undefined
    })
    return this.refreshing
  }

  signIn(action: 'login' | 'register', payload: object) {
    const version = this.version
    return this.locked(version, async () => {
      const { data } = await this.api.request<AuthResponse>({ method: 'post', url: '/auth/' + action, data: payload })
      this.check(version)
      this.publish('in')
      this.replace(data)
      return data.user
    })
  }

  recover(action: 'forgot-password' | 'verify-otp' | 'reset-password', payload: object, requestId?: string) {
    const version = this.version
    return this.locked(version, async () => {
      const response = await this.api.request({
        method: 'post', url: '/auth/' + action, data: payload,
        headers: requestId ? { 'X-Reset-Request': requestId } : undefined,
      })
      this.check(version)
      if (action === 'reset-password') {
        this.publish('out')
        this.replace()
      }
      return response
    })
  }

  async logout() {
    this.check(this.version)
    if (!this.state.initializing && !this.state.user) {
      throw new Error('Phiên đã thay đổi. Vui lòng đăng nhập lại.')
    }
    // Other tabs and reloads must see the sign-out even if the lock or CSRF bootstrap fails.
    this.publish('out')
    this.replace()
    return this.locked(this.version, async () => {
      await this.api.request({ method: 'post', url: '/auth/logout' })
    })
  }

  async request<T>(config: AxiosRequestConfig) {
    const version = this.version
    const writing = config.method && config.method.toLowerCase() !== 'get'
    const passwordChange = config.url === '/users/me/password'
    const attempt = async () => {
      this.check(version)
      const headers = this.token ? { ...config.headers, Authorization: 'Bearer ' + this.token } : config.headers
      const response = await this.api.request<T>({ ...config, headers })
      this.check(version)
      if (passwordChange) {
        this.publish('out')
        this.replace()
      }
      return response
    }
    for (let retry = 0; ; retry++) {
      const sent = this.token
      try {
        return await (passwordChange || (writing && this.needsCsrf()) ? this.locked(version, attempt) : attempt())
      } catch (error) {
        this.check(version)
        if (!axios.isAxiosError(error)) throw error
        if (error.response?.data?.code === 'CSRF_INVALID') this.csrfReady = false
        if (!sent || error.response?.status !== 401) throw error
        if (retry || error.response.data?.code !== 'TOKEN_EXPIRED') {
          if (this.token === sent) this.replace()
          throw error
        }
        if (sent === this.token) await this.refresh()
      }
    }
  }

  updateProfile(user: UserProfile) {
    if (user.id === this.state.user?.id) this.update(user)
  }
}

export const session = new BrowserSession(axios.create({
  baseURL: '/api/v1',
  timeout: 10000,
  headers: { Accept: 'application/json' },
}))
