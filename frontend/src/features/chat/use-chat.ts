import { useCallback, useEffect, useRef, useState } from 'react'
import { askAi, getChatMessages, getErrorMessage, listChatSessions, sendFeedback } from '../../lib/api'
import type { ChatSession, Citation } from '../../lib/api'

export type Message = {
  id: string
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  messageId?: number
  meta?: string
  refused?: boolean
}

const WELCOME_TEXT =
  'Xin chào! Mình là trợ lý của TicketGo. Bạn có thể hỏi về giá, lịch khởi hành, chính sách huỷ vé hoặc so sánh các tour.'

const welcomeMessages = (): Message[] => [{ id: 'welcome', role: 'assistant', content: WELCOME_TEXT }]

export function useChat(ownerId: string | number | null) {
  const [messages, setMessages] = useState<Message[]>(welcomeMessages)
  const [sessionId, setSessionId] = useState<number | undefined>()
  const [sessions, setSessions] = useState<ChatSession[]>([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  // Reset all per-user state when the authenticated user changes (adjust state during render).
  const [prevOwner, setPrevOwner] = useState(ownerId)
  if (prevOwner !== ownerId) {
    setPrevOwner(ownerId)
    setMessages(welcomeMessages())
    setSessionId(undefined)
    setSessions([])
    setLoading(false)
    setError('')
  }

  // Tracks the current owner so late responses of a previous user are dropped.
  const ownerRef = useRef(ownerId)
  useEffect(() => {
    ownerRef.current = ownerId
  }, [ownerId])

  const refreshSessions = useCallback(() => {
    if (ownerId == null) return
    listChatSessions()
      .then((rows) => {
        if (ownerRef.current === ownerId) setSessions(rows)
      })
      .catch(() => {})
  }, [ownerId])

  useEffect(() => {
    refreshSessions()
  }, [refreshSessions])

  const loadSession = async (id: number) => {
    setError('')
    try {
      const rows = await getChatMessages(id)
      if (ownerRef.current !== ownerId) return
      setSessionId(id)
      setMessages(
        rows.map((r) => ({
          id: `h-${r.id}`,
          role: r.role === 'user' ? 'user' : 'assistant',
          content: r.content,
          messageId: r.id,
        })),
      )
    } catch (err) {
      if (ownerRef.current === ownerId) setError(getErrorMessage(err))
    }
  }

  const startNew = () => {
    setSessionId(undefined)
    setMessages(welcomeMessages())
  }

  const send = async (text: string) => {
    const question = text.trim()
    if (!question || loading) return
    setError('')
    setMessages((prev) => [...prev, { id: `u-${Date.now()}`, role: 'user', content: question }])
    setLoading(true)
    try {
      const result = await askAi(question, sessionId)
      if (ownerRef.current !== ownerId) return
      setSessionId(result.sessionId)
      refreshSessions()
      setMessages((prev) => [
        ...prev,
        {
          id: `a-${result.messageId}`,
          role: 'assistant',
          content: result.answer,
          citations: result.citations,
          messageId: result.messageId,
          refused: result.refused,
          meta: `${result.provider} · ${result.latencyMs} ms${result.fallback ? ' · dự phòng' : ''}`,
        },
      ])
    } catch (err) {
      if (ownerRef.current === ownerId) setError(getErrorMessage(err))
    } finally {
      if (ownerRef.current === ownerId) setLoading(false)
    }
  }

  const vote = async (messageId: number, rating: number) => {
    try {
      await sendFeedback(messageId, rating)
    } catch {
      // ignore feedback errors
    }
  }

  return { messages, sessionId, sessions, loading, error, send, vote, startNew, loadSession }
}

export type ChatState = ReturnType<typeof useChat>
