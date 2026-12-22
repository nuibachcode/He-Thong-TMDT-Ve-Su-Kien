import type { ReactNode } from 'react'
import { statusTone } from '../lib/labels'

/** Small shared building blocks for the organizer and admin workspaces. */

/** Input look without a width, for filter bars that size each control themselves. */
export const inputBase =
  'rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none focus:border-brand-500 disabled:bg-slate-50'

export const inputClass = `w-full ${inputBase}`

export function StatusBadge({ status, label }: { status?: string | null; label: string }) {
  return (
    <span className={`inline-block whitespace-nowrap rounded-full px-2 py-0.5 text-xs font-medium ring-1 ${statusTone(status)}`}>
      {label}
    </span>
  )
}

export type TabItem<T extends string> = { id: T; label: string; badge?: number }

export function Tabs<T extends string>({
  items,
  active,
  onChange,
}: {
  items: TabItem<T>[]
  active: T
  onChange: (id: T) => void
}) {
  return (
    <div role="tablist" className="flex gap-1 overflow-x-auto border-b border-slate-200">
      {items.map((item) => (
        <button
          key={item.id}
          role="tab"
          aria-selected={active === item.id}
          onClick={() => onChange(item.id)}
          className={`-mb-px flex shrink-0 items-center gap-1.5 border-b-2 px-3 py-2.5 text-sm font-medium transition ${
            active === item.id
              ? 'border-brand-600 text-brand-700'
              : 'border-transparent text-slate-500 hover:text-slate-800'
          }`}
        >
          {item.label}
          {item.badge ? (
            <span className="rounded-full bg-rose-500 px-1.5 text-[10px] font-bold text-white">{item.badge}</span>
          ) : null}
        </button>
      ))}
    </div>
  )
}

export function Panel({ title, actions, children }: { title?: string; actions?: ReactNode; children: ReactNode }) {
  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-5">
      {(title || actions) && (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          {title && <h2 className="font-semibold text-slate-900">{title}</h2>}
          {actions}
        </div>
      )}
      {children}
    </section>
  )
}

export function StatCard({ label, value, tone = 'plain' }: { label: string; value: ReactNode; tone?: 'plain' | 'brand' }) {
  return (
    <div
      className={`rounded-2xl border p-4 ${
        tone === 'brand' ? 'border-brand-100 bg-brand-50' : 'border-slate-200 bg-white'
      }`}
    >
      <p className={`text-xs ${tone === 'brand' ? 'text-brand-700' : 'text-slate-500'}`}>{label}</p>
      <p className={`mt-1 text-lg font-bold ${tone === 'brand' ? 'text-brand-900' : 'text-slate-900'}`}>
        {value ?? '—'}
      </p>
    </div>
  )
}

export function Empty({ children }: { children: ReactNode }) {
  return <p className="rounded-xl bg-slate-50 p-6 text-center text-sm text-slate-500">{children}</p>
}

export function Notice({ kind, children }: { kind: 'error' | 'success'; children: ReactNode }) {
  return (
    <p
      role={kind === 'error' ? 'alert' : 'status'}
      className={`rounded-lg p-3 text-sm ${kind === 'error' ? 'bg-rose-50 text-rose-700' : 'bg-emerald-50 text-emerald-800'}`}
    >
      {children}
    </p>
  )
}

export function Field({ label, children, hint }: { label: string; children: ReactNode; hint?: string }) {
  return (
    <label className="block text-sm">
      <span className="font-medium text-slate-700">{label}</span>
      <div className="mt-1">{children}</div>
      {hint && <span className="mt-1 block text-xs text-slate-500">{hint}</span>}
    </label>
  )
}

/** A centered dialog; closes on the backdrop or the × button. */
export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  return (
    <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-slate-900/40 p-4" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className="my-8 w-full max-w-2xl rounded-2xl bg-white p-6 shadow-xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-4 flex items-start justify-between gap-4">
          <h2 className="text-lg font-semibold text-slate-900">{title}</h2>
          <button onClick={onClose} aria-label="Đóng" className="rounded-lg px-2 text-xl leading-none text-slate-400 hover:bg-slate-100">
            ×
          </button>
        </div>
        {children}
      </div>
    </div>
  )
}

/** "★ 4.6 (12 đánh giá)" on cards; nothing when there are no reviews yet. */
export function RatingBadge({ average, count, className = '' }: { average?: number; count?: number; className?: string }) {
  if (!count) return null
  return (
    <span className={`inline-flex items-center gap-1 text-xs text-slate-600 ${className}`}>
      <span className="text-amber-500">★</span>
      <strong className="text-slate-800">{(average ?? 0).toFixed(1)}</strong>
      <span>({count} đánh giá)</span>
    </span>
  )
}
