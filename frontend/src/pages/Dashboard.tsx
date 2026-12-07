import { useCallback, useEffect, useState } from 'react'
import { api, errorMessage, inr, when, type Account, type Notification } from '../api/client'
import { Alert } from './Alert'

export default function Dashboard() {
  const [accounts, setAccounts] = useState<Account[]>([])
  const [alerts, setAlerts] = useState<Notification[]>([])
  const [error, setError] = useState<string | null>(null)
  const [ok, setOk] = useState<string | null>(null)
  const [newType, setNewType] = useState('SAVINGS')
  const [depositTo, setDepositTo] = useState('')
  const [amount, setAmount] = useState('')

  const load = useCallback(async () => {
    try {
      const { data } = await api.get<Account[]>('/v1/accounts')
      setAccounts(data)
      setDepositTo((current) => current || data[0]?.id || '')
      setError(null)
    } catch (err) {
      setError(errorMessage(err))
    }
    // Alerts are a nice-to-have: don't fail the page if notification-service is down.
    api
      .get<Notification[]>('/v1/notifications')
      .then((r) => setAlerts(r.data))
      .catch(() => setAlerts([]))
  }, [])

  useEffect(() => {
    load()
  }, [load])

  async function openAccount() {
    setOk(null)
    try {
      const { data } = await api.post<Account>('/v1/accounts', { type: newType })
      setOk(`Opened ${data.type} account ${data.accountNumber}`)
      load()
    } catch (err) {
      setError(errorMessage(err))
    }
  }

  async function deposit() {
    setOk(null)
    try {
      await api.post(
        `/v1/accounts/${depositTo}/deposit`,
        { amount: Number(amount) },
        { headers: { 'Idempotency-Key': crypto.randomUUID() } },
      )
      setOk(`Deposited ${inr(Number(amount))}`)
      setAmount('')
      load()
    } catch (err) {
      setError(errorMessage(err))
    }
  }

  return (
    <>
      <h2>Your accounts</h2>
      <Alert text={error} />
      <Alert kind="ok" text={ok} />
      <table data-testid="accounts">
        <thead>
          <tr>
            <th>Account number</th>
            <th>Type</th>
            <th>Status</th>
            <th className="num">Balance</th>
          </tr>
        </thead>
        <tbody>
          {accounts.map((a) => (
            <tr key={a.id}>
              <td className="mono">{a.accountNumber}</td>
              <td>{a.type}</td>
              <td>{a.status}</td>
              <td className="num">{inr(a.balance)}</td>
            </tr>
          ))}
          {accounts.length === 0 && (
            <tr>
              <td colSpan={4} className="muted">
                No accounts yet. Open one below.
              </td>
            </tr>
          )}
        </tbody>
      </table>

      <div className="row">
        <div className="card">
          <h3>Open an account</h3>
          <select id="account-type" value={newType} onChange={(e) => setNewType(e.target.value)}>
            <option>SAVINGS</option>
            <option>CURRENT</option>
            <option>PREMIUM</option>
          </select>
          <button id="open-account" onClick={openAccount}>
            Open
          </button>
        </div>
        <div className="card">
          <h3>Deposit (demo cash-in)</h3>
          <select id="deposit-account" value={depositTo} onChange={(e) => setDepositTo(e.target.value)}>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.accountNumber}
              </option>
            ))}
          </select>
          <input
            id="deposit-amount"
            type="number"
            min="0.01"
            step="0.01"
            placeholder="Amount"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
          />
          <button id="deposit" onClick={deposit} disabled={!depositTo || !amount}>
            Deposit
          </button>
        </div>
      </div>

      <h3>Recent alerts</h3>
      <ul className="alerts" data-testid="notifications">
        {alerts.slice(0, 10).map((n) => (
          <li key={n.id}>
            <span className="tag">{n.channel}</span> {n.message} <span className="muted">{when(n.createdAt)}</span>
          </li>
        ))}
        {alerts.length === 0 && <li className="muted">No alerts yet.</li>}
      </ul>
    </>
  )
}
