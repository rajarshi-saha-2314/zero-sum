import { useEffect, useState } from 'react'
import { api, errorMessage, inr, when, type Account, type LedgerLine, type Transfer } from '../api/client'
import { Alert } from './Alert'

export default function History() {
  const [accounts, setAccounts] = useState<Account[]>([])
  const [accountId, setAccountId] = useState('')
  const [transfers, setTransfers] = useState<Transfer[]>([])
  const [lines, setLines] = useState<LedgerLine[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api
      .get<Account[]>('/v1/accounts')
      .then((r) => {
        setAccounts(r.data)
        setAccountId(r.data[0]?.id ?? '')
      })
      .catch((err) => setError(errorMessage(err)))
  }, [])

  useEffect(() => {
    if (!accountId) return
    setError(null)
    Promise.all([
      api.get<Transfer[]>('/v1/transfers', { params: { accountId } }),
      api.get<LedgerLine[]>(`/v1/ledger/accounts/${accountId}/entries`),
    ])
      .then(([t, l]) => {
        setTransfers(t.data)
        setLines(l.data)
      })
      .catch((err) => setError(errorMessage(err)))
  }, [accountId])

  return (
    <>
      <h2>History</h2>
      <select id="history-account" value={accountId} onChange={(e) => setAccountId(e.target.value)}>
        {accounts.map((a) => (
          <option key={a.id} value={a.id}>
            {a.accountNumber}
          </option>
        ))}
      </select>
      <Alert text={error} />

      <h3>Transfers</h3>
      <table data-testid="transfers">
        <thead>
          <tr>
            <th>When</th>
            <th>Direction</th>
            <th>Type</th>
            <th>Status</th>
            <th className="num">Amount</th>
            <th className="num">Fee</th>
          </tr>
        </thead>
        <tbody>
          {transfers.map((t) => (
            <tr key={t.id}>
              <td>{when(t.createdAt)}</td>
              <td>{t.sourceAccountId === accountId ? 'Sent' : 'Received'}</td>
              <td>{t.type}</td>
              <td>
                <span className={`status ${t.status}`}>{t.status}</span>
                {t.failureCode && <span className="muted"> ({t.failureCode})</span>}
              </td>
              <td className="num">{inr(t.amount)}</td>
              <td className="num">{t.sourceAccountId === accountId ? inr(t.fee) : '-'}</td>
            </tr>
          ))}
          {transfers.length === 0 && (
            <tr>
              <td colSpan={6} className="muted">
                No transfers.
              </td>
            </tr>
          )}
        </tbody>
      </table>

      <h3>Ledger (double-entry journal lines)</h3>
      <table data-testid="ledger">
        <thead>
          <tr>
            <th>When</th>
            <th>Entry</th>
            <th>Description</th>
            <th className="num">Debit</th>
            <th className="num">Credit</th>
          </tr>
        </thead>
        <tbody>
          {lines.map((l, i) => (
            <tr key={`${l.entryId}-${i}`}>
              <td>{when(l.createdAt)}</td>
              <td>{l.type}</td>
              <td>{l.description}</td>
              <td className="num">{l.direction === 'DEBIT' ? inr(l.amount) : ''}</td>
              <td className="num">{l.direction === 'CREDIT' ? inr(l.amount) : ''}</td>
            </tr>
          ))}
          {lines.length === 0 && (
            <tr>
              <td colSpan={5} className="muted">
                No ledger entries.
              </td>
            </tr>
          )}
        </tbody>
      </table>
    </>
  )
}
