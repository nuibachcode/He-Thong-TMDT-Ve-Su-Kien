import { createContext, useContext } from 'react'

export type ConfirmOptions = {
  title: string
  message?: string
  confirmLabel?: string
  cancelLabel?: string
  /** danger paints the confirm button red (delete, lock, log out). */
  tone?: 'danger' | 'primary'
}

export type PromptOptions = ConfirmOptions & {
  label?: string
  placeholder?: string
  /** When true the confirm button stays disabled until something is typed. */
  required?: boolean
  maxLength?: number
}

export type ConfirmApi = {
  /** Resolves true when the user confirms, false when they cancel. */
  confirm: (options: ConfirmOptions) => Promise<boolean>
  /** Resolves the trimmed text, or null when cancelled. */
  prompt: (options: PromptOptions) => Promise<string | null>
}

export const ConfirmContext = createContext<ConfirmApi | null>(null)

export function useConfirm(): ConfirmApi {
  const api = useContext(ConfirmContext)
  if (!api) throw new Error('useConfirm must be used inside ConfirmProvider')
  return api
}
