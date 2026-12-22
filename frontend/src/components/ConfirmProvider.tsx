import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { ConfirmContext, type ConfirmApi, type PromptOptions } from '../lib/confirm-context'

type Pending = PromptOptions & { withInput: boolean; resolve: (value: string | null) => void }

/**
 * One in-page dialog for every "Bạn có chắc...?" question, instead of the browser's
 * window.confirm/prompt, which looks foreign, cannot be styled and blocks the page.
 */
export default function ConfirmProvider({ children }: { children: ReactNode }) {
  const [pending, setPending] = useState<Pending | null>(null)
  const [text, setText] = useState('')
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const confirmRef = useRef<HTMLButtonElement>(null)

  const open = useCallback(
    (options: PromptOptions, withInput: boolean) =>
      new Promise<string | null>((resolve) => {
        setText('')
        setPending({ ...options, withInput, resolve })
      }),
    [],
  )

  const api = useMemo<ConfirmApi>(
    () => ({
      confirm: (options) => open(options, false).then((value) => value !== null),
      prompt: (options) => open(options, true),
    }),
    [open],
  )

  const close = useCallback(
    (value: string | null) => {
      pending?.resolve(value)
      setPending(null)
    },
    [pending],
  )

  useEffect(() => {
    if (!pending) return
    ;(pending.withInput ? inputRef.current : confirmRef.current)?.focus()
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') close(null)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [pending, close])

  const trimmed = text.trim()
  const blocked = !!pending?.withInput && !!pending.required && !trimmed
  const danger = pending?.tone !== 'primary'

  return (
    <ConfirmContext.Provider value={api}>
      {children}
      {pending && (
        <div className="fixed inset-0 z-50 grid place-items-center bg-slate-900/40 p-4" onClick={() => close(null)}>
          <div
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="confirm-title"
            className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 id="confirm-title" className="text-lg font-semibold text-slate-900">
              {pending.title}
            </h2>
            {pending.message && <p className="mt-2 text-sm leading-relaxed text-slate-600">{pending.message}</p>}
            {pending.withInput && (
              <label className="mt-4 block text-sm">
                {pending.label && <span className="mb-1 block font-medium text-slate-700">{pending.label}</span>}
                <textarea
                  ref={inputRef}
                  rows={3}
                  value={text}
                  maxLength={pending.maxLength ?? 500}
                  onChange={(e) => setText(e.target.value)}
                  placeholder={pending.placeholder}
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-100"
                />
              </label>
            )}
            <div className="mt-6 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => close(null)}
                className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100"
              >
                {pending.cancelLabel ?? 'Huỷ'}
              </button>
              <button
                ref={confirmRef}
                type="button"
                disabled={blocked}
                onClick={() => close(pending.withInput ? trimmed : '')}
                className={`rounded-lg px-4 py-2 text-sm font-semibold text-white disabled:opacity-50 ${
                  danger ? 'bg-rose-600 hover:bg-rose-700' : 'bg-brand-600 hover:bg-brand-700'
                }`}
              >
                {pending.confirmLabel ?? 'Đồng ý'}
              </button>
            </div>
          </div>
        </div>
      )}
    </ConfirmContext.Provider>
  )
}
