export function Alert({ kind = 'error', text }: { kind?: 'error' | 'ok' | 'info'; text: string | null }) {
  if (!text) return null
  return (
    <div className={`alert ${kind}`} role="alert" data-testid={`alert-${kind}`}>
      {text}
    </div>
  )
}
