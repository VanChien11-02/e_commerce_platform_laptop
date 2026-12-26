import { afterEach, describe, expect, it, vi } from 'vitest'
import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import { QueryClient } from '@tanstack/react-query'
import { BrowserSession } from './session'

const user = { id: 1, role: 'CUSTOMER', email: 'fixture@example.org' }
const auth = (id = 1) => ({ accessToken: crypto.randomUUID(), user: { ...user, id } })
function failure(status: number, code: string) {
  const error = new AxiosError()
  Object.assign(error, { response: { status, data: { code } } })
  return error
}
const expired = failure(401, 'TOKEN_EXPIRED')

function setup() {
  const api = axios.create()
  const request = vi.spyOn(api, 'request')
  const session = new BrowserSession(api)
  return { request, session }
}

function shareStorage() {
  const storage = new Map<string, string>()
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, value),
  })
}

async function restoredTab() {
  const tab = setup()
  tab.request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: auth() })
  await tab.session.bootstrap()
  tab.request.mockClear()
  return tab
}

afterEach(() => vi.unstubAllGlobals())

describe('BrowserSession', () => {
  it('uses CSRF without bearer or retries and signs out other tabs only after reset succeeds', async () => {
    shareStorage()
    const tab = await restoredTab()
    const other = await restoredTab()
    const id = crypto.randomUUID()
    tab.request.mockResolvedValueOnce({ data: { message: 'Đã nhận' } })
      .mockResolvedValueOnce({ headers: { 'x-reset-request': id } })
      .mockRejectedValueOnce(expired)
      .mockResolvedValueOnce({})
    await tab.session.recover('forgot-password', { email: user.email })
    const verified = await tab.session.recover('verify-otp', { email: user.email, otp: '000001' })
    expect(verified.headers['x-reset-request']).toBe(id)
    const reset = () => tab.session.recover('reset-password', { newPassword: 'fixture' }, id)
    await expect(reset()).rejects.toBe(expired)
    expect(tab.session.snapshot().user).toEqual(user)
    await reset()
    expect(tab.request.mock.calls.map(([c]) => c.url)).toEqual([
      '/auth/forgot-password', '/auth/verify-otp', '/auth/reset-password', '/auth/reset-password',
    ])
    for (const [config] of tab.request.mock.calls) expect(config.headers?.Authorization).toBeUndefined()
    expect(tab.request.mock.calls.at(-1)?.[0].headers?.['X-Reset-Request']).toBe(id)
    expect(tab.session.snapshot().user).toBeNull()
    other.session.syncTabs()
    expect(other.session.snapshot().user).toBeNull()
  })

  it('bootstraps CSRF before public recovery and refreshes it only on explicit resubmission', async () => {
    const { session, request } = setup()
    request.mockResolvedValueOnce({}).mockRejectedValueOnce(failure(403, 'CSRF_INVALID')).mockResolvedValue({})
    const submit = () => session.recover('forgot-password', { email: user.email })
    await expect(submit()).rejects.toThrow()
    expect(request).toHaveBeenCalledTimes(2)
    await submit()
    expect(request.mock.calls.map(([c]) => c.url)).toEqual(['/health', '/auth/forgot-password', '/health', '/auth/forgot-password'])
  })

  it('waits for health and a single refresh during slow bootstrap and reload', async () => {
    const { request, session } = setup()
    let finish!: () => void
    const ready = new Promise<void>(resolve => { finish = resolve })
    request.mockImplementation(async config => {
      if (config.url === '/health') return { data: {} }
      await ready
      return { data: auth() }
    })
    const result = Promise.all([session.bootstrap(), session.bootstrap()])
    expect(session.snapshot().initializing).toBe(true)
    finish()
    await result
    expect(session.snapshot()).toMatchObject({ initializing: false, user })
    expect(request.mock.calls.map(([c]) => c.url)).toEqual(['/health', '/auth/refresh'])
  })

  it('three expired requests share rotation, late responses reuse it and retries stop after one', async () => {
    const { session, request } = setup()
    const first = auth()
    const next = auth()
    request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: first })
    await session.bootstrap()
    request.mockClear().mockImplementation(async config => {
      if (config.url === '/auth/refresh') {
        expect(config.headers?.Authorization).toBeUndefined()
        return { data: next }
      }
      if (config.headers?.Authorization === 'Bearer ' + first.accessToken) throw expired
      return { data: 'ok' }
    })
    const get = () => session.request({ url: '/users/me' })
    await Promise.all([get(), get(), get()])
    expect(request).toHaveBeenCalledTimes(7)
    request.mockClear().mockRejectedValueOnce(expired).mockResolvedValueOnce({ data: auth() }).mockRejectedValueOnce(expired)
    await expect(get()).rejects.toBe(expired)
    expect(request).toHaveBeenCalledTimes(3)
    expect(session.snapshot().user).toBeNull()
  })

  it.each([failure(403, 'ACCESS_DENIED'), new AxiosError('offline')])('never retries denied or failed writes', async error => {
    const { session, request } = setup()
    request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: auth() })
    await session.bootstrap()
    request.mockClear().mockRejectedValue(error)
    await expect(session.request({ method: 'put', url: '/users/me' })).rejects.toBe(error)
    expect(request).toHaveBeenCalledTimes(1)
    expect(session.snapshot().user).toEqual(user)
  })

  it('requests a fresh CSRF cookie for the next explicit write after a CSRF failure', async () => {
    const { session, request } = setup()
    request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: auth() })
    await session.bootstrap()
    request.mockClear().mockRejectedValueOnce(failure(403, 'CSRF_INVALID')).mockResolvedValue({})
    const write = () => session.request({ method: 'put', url: '/users/me' })
    await expect(write()).rejects.toThrow()
    expect(request).toHaveBeenCalledTimes(1)
    await write()
    expect(request.mock.calls.map(([c]) => c.url)).toEqual(['/users/me', '/health', '/users/me'])
  })

  it('never dispatches a stale request with a replacement identity after a late expiry', async () => {
    const { session, request } = setup()
    request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: auth() })
    await session.bootstrap()
    let expire!: () => void
    request.mockClear().mockImplementationOnce(() => new Promise((_, reject) => { expire = () => reject(expired) }))
    const late = session.request({ url: '/users/me', method: 'put' })
    request.mockResolvedValueOnce({ data: auth(2) })
    await session.signIn('login', {})
    expire()
    await expect(late).rejects.toThrow(/Phiên đã thay đổi/)
    expect(request).toHaveBeenCalledTimes(2)
    expect(session.snapshot().user?.id).toBe(2)
  })

  it('stops and clears the session when no Web Lock is available and the cookie changes account', async () => {
    vi.stubGlobal('navigator', {})
    const { session, request } = setup()
    request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: auth() })
    await session.bootstrap()
    request.mockClear().mockRejectedValueOnce(expired).mockResolvedValueOnce({ data: auth(2) })
    await expect(session.request({ url: '/users/me' })).rejects.toThrow(/Tài khoản đã thay đổi/)
    expect(session.snapshot().user).toBeNull()
    expect(request).toHaveBeenCalledTimes(2)
  })

  it('clears private cache when refresh fails or switching accounts', async () => {
    const { session, request } = setup()
    const cache = new QueryClient()
    session.onIdentityChange(() => cache.clear())
    request.mockResolvedValueOnce({}).mockResolvedValueOnce({ data: auth() })
    await session.bootstrap()
    cache.setQueryData(['private'], user)
    request.mockResolvedValueOnce({ data: auth(2) })
    await session.signIn('login', {})
    expect(request.mock.calls.at(-1)?.[0].headers?.Authorization).toBeUndefined()
    expect(cache.getQueryData(['private'])).toBeUndefined()
    cache.setQueryData(['private'], 'second')
    request.mockRejectedValueOnce(expired).mockRejectedValueOnce(failure(401, 'INVALID_REFRESH_TOKEN'))
    await expect(session.request({ url: '/users/me' })).rejects.toThrow()
    expect(session.snapshot().user).toBeNull()
    expect(cache.getQueryData(['private'])).toBeUndefined()
  })

  it('keeps all tabs and a reload signed out when CSRF setup fails offline during logout', async () => {
    shareStorage()
    const a = await restoredTab()
    const b = await restoredTab()
    vi.stubGlobal('document', { cookie: '' })
    a.request.mockRejectedValueOnce(new AxiosError('offline'))
    await expect(a.session.logout()).rejects.toThrow('offline')
    expect(a.request.mock.calls.map(([c]) => c.url)).toEqual(['/health'])
    expect(a.session.snapshot().user).toBeNull()
    b.session.syncTabs()
    expect(b.session.snapshot().user).toBeNull()
    const reloaded = setup()
    reloaded.request.mockResolvedValue({ data: auth() })
    await reloaded.session.bootstrap()
    expect(reloaded.request).not.toHaveBeenCalled()
    expect(reloaded.session.snapshot()).toEqual({ initializing: false, user: null })
  })

  it('signals logout before waiting for a lock and refuses to revoke a replacement session', async () => {
    shareStorage()
    const a = await restoredTab()
    const b = await restoredTab()
    let release!: () => void
    const lock = new Promise<void>(resolve => { release = resolve })
    vi.stubGlobal('navigator', { locks: { request: (_: string, run: () => Promise<void>) => lock.then(run) } })
    const pending = a.session.logout()
    b.session.syncTabs()
    expect(b.session.snapshot().user).toBeNull()
    expect(a.request).not.toHaveBeenCalled()
    vi.stubGlobal('navigator', {})
    b.request.mockResolvedValueOnce({ data: auth(2) })
    await b.session.signIn('login', {})
    release()
    await expect(pending).rejects.toThrow(/Phiên đã thay đổi/)
    expect(a.request).not.toHaveBeenCalled()
    b.session.syncTabs()
    expect(b.session.snapshot().user?.id).toBe(2)
  })

  it.each([true, false])('never publishes logout from a stale tab (storage event processed = %s)', async synced => {
    shareStorage()
    const old = await restoredTab()
    const current = await restoredTab()
    current.request.mockResolvedValueOnce({ data: auth(2) })
    await current.session.signIn('login', {})
    if (synced) old.session.syncTabs()
    old.request.mockResolvedValue({})
    await expect(old.session.logout()).rejects.toThrow(/Phiên đã thay đổi/)
    expect(old.request).not.toHaveBeenCalled()
    current.session.syncTabs()
    expect(current.session.snapshot().user?.id).toBe(2)
  })

  it('logout wins over a late bootstrap and never passes the old bearer', async () => {
    const { session, request } = setup()
    let finish!: () => void
    const ready = new Promise<void>(resolve => { finish = resolve })
    request.mockImplementation(async (config: AxiosRequestConfig) => {
      if (config.url === '/auth/refresh') await ready
      return { data: auth() }
    })
    const started = session.bootstrap()
    await vi.waitFor(() => expect(request).toHaveBeenCalledTimes(2))
    const done = session.logout()
    finish()
    await Promise.all([started, done])
    expect(session.snapshot().user).toBeNull()
    const logout = request.mock.calls.at(-1)?.[0]
    expect(logout?.url).toBe('/auth/logout')
    expect(logout?.headers?.Authorization).toBeUndefined()
  })

  it('serializes tabs and refuses a queued password write from a replaced identity', async () => {
    let lock = Promise.resolve()
    vi.stubGlobal('navigator', { locks: { request: (_: string, fn: () => Promise<void>) => {
      const current = lock.then(fn)
      lock = current.catch(() => {})
      return current
    } } })
    shareStorage()
    const a = setup()
    const b = setup()
    let simultaneous = 0
    let peak = 0
    for (const { request } of [a, b]) {
      request.mockImplementation(async () => {
        peak = Math.max(++simultaneous, peak)
        await Promise.resolve()
        simultaneous--
        return { data: auth() }
      })
    }
    await Promise.all([a.session.bootstrap(), b.session.bootstrap()])
    expect(peak).toBe(1)
    a.request.mockResolvedValueOnce({ data: auth(2) })
    b.request.mockClear()
    await Promise.all([a.session.signIn('login', {}), expect(b.session.request({ method: 'put', url: '/users/me/password' })).rejects.toThrow()])
    expect(b.request).not.toHaveBeenCalled()
    expect(b.session.snapshot().user).toBeNull()
  })
})
