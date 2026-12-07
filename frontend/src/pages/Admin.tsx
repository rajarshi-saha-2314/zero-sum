import { useCallback, useEffect, useState } from 'react'
import { api, errorMessage, inr, when, type ReconciliationReport } from '../api/client'
import { Alert } from './Alert'

export default function Admin() {
  const [reports, setReports] = useState<ReconciliationReport[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    api
      .get<ReconciliationReport[]>('/v1/admin/reconciliation/reports')
      .then((r) => setReports(r.data))
      .catch((err) => setError(errorMessage(err)))
  }, [])

  useEffect(load, [load])

  async function run() {
    setBusy(true)
    setError(null)
    try {
      await api.post('/v1/admin/reconciliation/run', null, { timeout: 60000 })
      load()
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <h2>Reconciliation</h2>
      <p className="muted">
        Compares every account's balance with the balance derived from the ledger. Runs daily at 02:00 IST.
      </p>
      <button id="run-reconciliation" onClick={run} disabled={busy}>
        {busy ? 'Running…' : 'Run now'}
      </button>
      <Alert text={error} />
      <table data-testid="reports">
        <thead>
          <tr>
            <th>Started</th>
            <th>Trigger</th>
            <th>Status</th>
            <th className="num">Accounts</th>
            <th className="num">Mismatches</th>
            <th className="num">Ledger total</th>
          </tr>
        </thead>
        <tbody>
          {reports.map((r) => (
            <tr key={r.id}>
              <td>{when(r.startedAt)}</td>
              <td>{r.triggeredBy}</td>
              <td>
                <span className={`status ${r.status}`}>{r.status}</span>
              </td>
              <td className="num">{r.accountsChecked ?? '-'}</td>
              <td className="num">{r.mismatchCount ?? '-'}</td>
              <td className="num">{inr(r.ledgerTotal)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {reports
        .filter((r) => r.mismatches.length > 0)
        .slice(0, 1)
        .map((r) => (
          <div key={r.id} className="card">
            <h3>Mismatches in the latest failing run</h3>
            <table>
              <thead>
                <tr>
                  <th>Account</th>
                  <th className="num">Ledger</th>
                  <th className="num">Account</th>
                  <th className="num">Difference</th>
                </tr>
              </thead>
              <tbody>
                {r.mismatches.map((m) => (
                  <tr key={m.accountId}>
                    <td className="mono">{m.accountNumber}</td>
                    <td className="num">{inr(m.ledgerBalance)}</td>
                    <td className="num">{inr(m.accountBalance)}</td>
                    <td className="num">{inr(m.difference)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ))}
    </>
  )
}
