import { useEffect, useState, type FormEvent } from 'react'
import { api, errorMessage, inr, type Account, type Transfer } from '../api/client'
import { Alert } from './Alert'

const FINAL = ['COMPLETED', 'FAILED']

export default function TransferPage() {
  const [accounts, setAccounts] = useState<Account[]>([])
  const [source, setSource] = useState('')
  const [destination, setDestination] = useState('')
  const [amount, setAmount] = useState('')
  const [type, setType] = useState('DOMESTIC')
  const [transfer, setTransfer] = useState<Transfer | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    api
      .get<Account[]>('/v1/accounts')
      .then((r) => {
        setAccounts(r.data)
        setSource(r.data[0]?.id ?? '')
      })
      .catch((err) => setError(errorMessage(err)))
  }, [])

  // The saga runs asynchronously: poll until the transfer reaches a final state.
  useEffect(() => {
    if (!transfer || FINAL.includes(transfer.status)) return
    const timer = setTimeout(async () => {
      try {
        const { data } = await api.get<Transfer>(`/v1/transfers/${transfer.id}`)
        setTransfer(data)
      } catch (err) {
        setError(errorMessage(err))
      }
    }, 700)
    return () => clearTimeout(timer)
  }, [transfer])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    setTransfer(null)
    setBusy(true)
    try {
      // A new key per submit: retrying this request (e.g. after a timeout) can never pay twice.
      const { data } = await api.post<Transfer>(
        '/v1/transfers',
        { sourceAccountId: source, destinationAccountNumber: destination.trim(), amount: Number(amount), type },
        { headers: { 'Idempotency-Key': crypto.randomUUID() } },
      )
      setTransfer(data)
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  const done = transfer && FINAL.includes(transfer.status)

  return (
    <>
      <h2>Send money</h2>
      <form className="card narrow" onSubmit={submit}>
        <label>
          From
          <select id="source" value={source} onChange={(e) => setSource(e.target.value)} required>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.accountNumber} ({inr(a.balance)})
              </option>
            ))}
          </select>
        </label>
        <label>
          To account number
          <input
            id="destination"
            value={destination}
            onChange={(e) => setDestination(e.target.value)}
            placeholder="ZS..."
            required
          />
        </label>
        <label>
          Amount (₹)
          <input
            id="amount"
            type="number"
            min="0.01"
            step="0.01"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
            required
          />
        </label>
        <label>
          Type
          <select id="transfer-type" value={type} onChange={(e) => setType(e.target.value)}>
            <option>DOMESTIC</option>
            <option>INTERNATIONAL</option>
          </select>
        </label>
        <Alert text={error} />
        <button id="send" type="submit" disabled={busy || !source}>
          Send
        </button>
      </form>

      {transfer && (
        <div className="card narrow" data-testid="transfer-result">
          <h3>
            Transfer <span className="mono">{transfer.id.slice(0, 8)}</span>:{' '}
            <span id="transfer-status" className={`status ${transfer.status}`}>
              {transfer.status}
            </span>
          </h3>
          <p>
            Amount {inr(transfer.amount)} + fee {inr(transfer.fee)} = {inr(transfer.totalDebited)}
          </p>
          {!done && <p className="muted">Processing…</p>}
          {transfer.status === 'FAILED' && (
            <Alert text={`Failed: ${transfer.failureCode}. No money left your account.`} />
          )}
          {transfer.status === 'COMPLETED' && <Alert kind="ok" text="Money delivered." />}
        </div>
      )}
    </>
  )
}
