import type { ReactNode } from 'react'
import { useAuth } from '../auth/auth-context'
import { ChatContext } from './chat-context'
import { useChat } from './use-chat'

export function ChatProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth()
  const chat = useChat(user?.id ?? null)
  return <ChatContext.Provider value={chat}>{children}</ChatContext.Provider>
}
