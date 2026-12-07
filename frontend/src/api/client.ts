import axios, { AxiosError } from 'axios'

export const TOKEN_KEY = 'zerosum.token'

export const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  timeout: 15000,
  // ngrok's free tier shows an HTML warning page to browsers unless this header is present.
  headers: { 'ngrok-skip-browser-warning': 'true' },
})

api.interceptors.request.use((config) => {
  const token = sessionStorage.getItem(TOKEN_KEY)
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

export const OFFLINE_MESSAGE = 'Backend is offline. The demo server may be sleeping.'

export function isOffline(err: unknown): boolean {
  if (!(err instanceof AxiosError)) return false
  const status = err.response?.status
  return !err.response || status === 502 || status === 503 || status === 504
}

/** A message a user can act on: the API's own message where there is one. */
export function errorMessage(err: unknown): string {
  if (isOffline(err)) return OFFLINE_MESSAGE
  if (err instanceof AxiosError) {
    const body = err.response?.data as { code?: string; message?: string } | undefined
    if (err.response?.status === 401) return 'Your session has expired. Please log in again.'
    if (body?.message) return body.message
    return `Request failed (${err.response?.status})`
  }
  return 'Something went wrong.'
}

export interface Account {
  id: string
  accountNumber: string
  type: string
  status: string
  currency: string
  balance: number
  createdAt: string
}

export interface Transfer {
  id: string
  sourceAccountId: string
  destinationAccountId: string | null
  amount: number
  fee: number
  totalDebited: number
  currency: string
  type: string
  status: 'PENDING' | 'DEBITED' | 'COMPENSATING' | 'COMPLETED' | 'FAILED' | string
  failureCode: string | null
  createdAt: string
}

export interface LedgerLine {
  entryId: string
  reference: string
  type: string
  description: string
  direction: 'DEBIT' | 'CREDIT'
  amount: number
  currency: string
  createdAt: string
}

export interface Notification {
  id: string
  transferId: string
  channel: string
  eventType: string
  message: string
  createdAt: string
}

export interface ReconciliationReport {
  id: string
  status: string
  triggeredBy: string
  startedAt: string
  finishedAt: string | null
  accountsChecked: number | null
  mismatchCount: number | null
  ledgerTotal: number | null
  mismatches: {
    accountId: string
    accountNumber: string
    ledgerBalance: number
    accountBalance: number
    difference: number
  }[]
}

export const inr = (n: number | null | undefined) =>
  n == null ? '-' : `₹${Number(n).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

export const when = (iso: string | null | undefined) => (iso ? new Date(iso).toLocaleString() : '-')
