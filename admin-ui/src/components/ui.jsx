import { useState } from 'react'
import { AlertTriangle, Check, Copy } from 'lucide-react'

/** The RouteWarden mark: two gate posts and a barrier. */
export function GateMark({ size = 22 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" className="gate-mark">
      <rect x="3" y="3" width="4" height="18" rx="1.4" fill="currentColor" />
      <rect x="17" y="3" width="4" height="18" rx="1.4" fill="currentColor" />
      <rect x="7" y="9" width="10" height="3" rx="1.5" className="gate-mark-bar" />
    </svg>
  )
}

export function PageHeader({ title, description, actions }) {
  return (
    <div className="page-header">
      <div>
        <h1>{title}</h1>
        {description && <p className="page-description">{description}</p>}
      </div>
      {actions && <div className="page-actions">{actions}</div>}
    </div>
  )
}

/** tone: good | warn | bad | neutral */
export function StatusBadge({ tone = 'neutral', children }) {
  return <span className={`badge badge-${tone}`}>{children}</span>
}

export function EmptyState({ title, children, action }) {
  return (
    <div className="empty-state">
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action}
    </div>
  )
}

export function LoadingState({ label = 'Loading…' }) {
  return (
    <div className="loading-state" role="status">
      <span className="spinner" aria-hidden="true" />
      {label}
    </div>
  )
}

export function ErrorState({ error, onRetry }) {
  return (
    <div className="error-state" role="alert">
      <AlertTriangle size={18} aria-hidden="true" />
      <div>
        <strong>This page could not load.</strong>
        <p>{error?.message}</p>
      </div>
      {onRetry && (
        <button type="button" className="button button-secondary" onClick={onRetry}>
          Try again
        </button>
      )}
    </div>
  )
}

export async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    const field = document.createElement('textarea')
    field.value = text
    document.body.appendChild(field)
    field.select()
    const ok = document.execCommand('copy')
    field.remove()
    return ok
  }
}

/** A block of example code with a copy button. */
export function CodeBlock({ children, label = 'Copy' }) {
  const [copied, setCopied] = useState(false)
  async function copy() {
    if (await copyText(children)) {
      setCopied(true)
      setTimeout(() => setCopied(false), 1800)
    }
  }
  return (
    <div className="code-block">
      <pre>{children}</pre>
      <button type="button" className="code-copy" onClick={copy}>
        {copied ? <Check size={14} aria-hidden="true" /> : <Copy size={14} aria-hidden="true" />}
        {copied ? 'Copied' : label}
      </button>
    </div>
  )
}

export function Switch({ id, label, hint, checked, onChange }) {
  return (
    <label className="switch" htmlFor={id}>
      <input id={id} type="checkbox" checked={checked} onChange={onChange} />
      <span className="switch-track" aria-hidden="true" />
      <span className="switch-text">
        <span>{label}</span>
        {hint && <small>{hint}</small>}
      </span>
    </label>
  )
}
