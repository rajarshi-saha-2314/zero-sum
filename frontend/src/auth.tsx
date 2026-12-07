import { createContext, useContext, useState, type ReactNode } from 'react'
import { TOKEN_KEY } from './api/client'

interface Session {
  token: string | null
  role: string | null
  login: (token: string) => void
  logout: () => void
}

const AuthContext = createContext<Session | null>(null)

// The gateway verifies the signature; the UI only reads the role to decide what to show.
function roleOf(token: string | null): string | null {
  if (!token) return null
  try {
    const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))
    if (payload.exp && payload.exp * 1000 < Date.now()) return null
    return payload.role ?? null
  } catch {
    return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => {
    const stored = sessionStorage.getItem(TOKEN_KEY)
    return roleOf(stored) ? stored : null
  })
  const login = (t: string) => {
    sessionStorage.setItem(TOKEN_KEY, t)
    setToken(t)
  }
  const logout = () => {
    sessionStorage.removeItem(TOKEN_KEY)
    setToken(null)
  }
  return (
    <AuthContext.Provider value={{ token, role: roleOf(token), login, logout }}>{children}</AuthContext.Provider>
  )
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth(): Session {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth outside AuthProvider')
  return ctx
}
