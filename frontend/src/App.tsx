import { NavLink, Navigate, Route, Routes } from 'react-router-dom'
import { useAuth } from './auth'
import Admin from './pages/Admin'
import Dashboard from './pages/Dashboard'
import History from './pages/History'
import Login from './pages/Login'
import TransferPage from './pages/Transfer'

export default function App() {
  const { token, role, logout } = useAuth()

  if (!token) {
    return (
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    )
  }

  return (
    <>
      <header className="topbar">
        <span className="brand">ZeroSum</span>
        <nav>
          <NavLink to="/">Dashboard</NavLink>
          <NavLink to="/transfer">Transfer</NavLink>
          <NavLink to="/history">History</NavLink>
          {role === 'ADMIN' && <NavLink to="/admin">Reconciliation</NavLink>}
        </nav>
        <button id="logout" className="link" onClick={logout} data-testid="logout">
          Log out
        </button>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<Dashboard />} />
          <Route path="/transfer" element={<TransferPage />} />
          <Route path="/history" element={<History />} />
          <Route path="/admin" element={role === 'ADMIN' ? <Admin /> : <Navigate to="/" replace />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
    </>
  )
}
