import { createContext, useContext } from 'react'
import type { ChatState } from './use-chat'

export const ChatContext = createContext<ChatState | null>(null)

export function useSharedChat(): ChatState {
  const ctx = useContext(ChatContext)
  if (!ctx) throw new Error('useSharedChat must be used inside ChatProvider')
  return ctx
}
