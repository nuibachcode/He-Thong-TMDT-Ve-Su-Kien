import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import {
  TOKEN_KEY,
  fetchMe,
  login as loginApi,
  onSessionExpired,
  register as registerApi,
} from '../../lib/api'
import type { AuthPayload, User } from '../../lib/api'

type AuthContextValue = {
  user: User | null
  loading: boolean
  login: (email: string, password: string) => Promise<User>
  register: (input: {
    email: string
    password: string
    fullName: string
    phone?: string
  }) => Promise<User>
  setAuth: (payload: AuthPayload) => User
  refresh: () => Promise<void>
  revalidate: () => Promise<void>
  logout: () => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

const RESTORE_RETRY_MS = 5_000

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => onSessionExpired(() => setUser(null)), [])

  useEffect(() => {
    const token = localStorage.getItem(TOKEN_KEY)
    if (!token) {
      setLoading(false)
      return
    }
    let cancelled = false
    let retry: number | undefined
    // True once the user has logged out, logged in again or been expired.
    const isStale = () => cancelled || localStorage.getItem(TOKEN_KEY) !== token
    const restore = () => {
      fetchMe()
        .then((me) => {
          if (!isStale()) setUser(me)
        })
        .catch(() => {
          // Keep the token (e.g. 503, network error) and try again later.
          if (!isStale()) retry = window.setTimeout(restore, RESTORE_RETRY_MS)
        })
        .finally(() => setLoading(false))
    }
    restore()
    return () => {
      cancelled = true
      window.clearTimeout(retry)
    }
  }, [])

  const persist = useCallback((payload: AuthPayload) => {
    localStorage.setItem(TOKEN_KEY, payload.accessToken)
    setUser(payload.user)
    return payload.user
  }, [])

  const login = useCallback(
    async (email: string, password: string) => persist(await loginApi(email, password)),
    [persist],
  )

  const register = useCallback(
    async (input: { email: string; password: string; fullName: string; phone?: string }) =>
      persist(await registerApi(input)),
    [persist],
  )

  const refresh = useCallback(async () => {
    const me = await fetchMe()
    setUser(me)
  }, [])

  // Never rejects: a 401 signs out through the api interceptor, other failures keep the session.
  const revalidate = useCallback(async () => {
    const token = localStorage.getItem(TOKEN_KEY)
    if (!token) return
    try {
      const me = await fetchMe()
      if (localStorage.getItem(TOKEN_KEY) === token) setUser(me)
    } catch {
      // Handled by the interceptor or retried on the next navigation.
    }
  }, [])

  const logout = useCallback(() => {
    localStorage.removeItem(TOKEN_KEY)
    setUser(null)
  }, [])

  const value = useMemo(
    () => ({ user, loading, login, register, setAuth: persist, refresh, revalidate, logout }),
    [user, loading, login, register, persist, refresh, revalidate, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth phai nam trong <AuthProvider>')
  return ctx
}
