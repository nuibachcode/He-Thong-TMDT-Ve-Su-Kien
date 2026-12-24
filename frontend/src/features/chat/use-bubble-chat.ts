import { useCallback, useEffect, useRef, useState } from 'react'
import axios from 'axios'
import { askAi, getErrorMessage } from '../../lib/api'
import type { Citation } from '../../lib/api'

export type BubbleMessage = {
  id: string
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  refused?: boolean
}

const WELCOME_TEXT =
  'Xin chào! Mình là trợ lý của TicketGo. Bạn có thể hỏi về giá, lịch khởi hành, chính sách huỷ vé hoặc so sánh các tour.'

const welcomeMessages = (): BubbleMessage[] => [{ id: 'welcome', role: 'assistant', content: WELCOME_TEXT }]

/**
 * Compact chat state for the floating bubble. Independent of the /chat page: it keeps no session list
 * and lives as long as the component that owns it (the bubble is remounted when the user changes).
 */
export function useBubbleChat() {
  const [messages, setMessages] = useState<BubbleMessage[]>(welcomeMessages)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [authRequired, setAuthRequired] = useState(false)
  // Mirrors sessionIdRef for rendering: the expand link opens this conversation on the /chat page.
  const [sessionId, setSessionId] = useState<number | undefined>(undefined)
  const sessionIdRef = useRef<number | undefined>(undefined)
  const loadingRef = useRef(false)
  const counterRef = useRef(0)
  // Bumped on new conversation and on unmount; responses started under an older value are ignored.
  const generationRef = useRef(0)

  useEffect(() => {
    // Not a ref-to-DOM value: only the counter object is read in cleanup, so the lint rule does not apply.
    const generation = generationRef
    return () => {
      generation.current += 1
    }
  }, [])

  const startNew = useCallback(() => {
    generationRef.current += 1
    sessionIdRef.current = undefined
    setSessionId(undefined)
    loadingRef.current = false
    setMessages(welcomeMessages())
    setLoading(false)
    setError('')
    setAuthRequired(false)
  }, [])

  const send = useCallback(async (text: string) => {
    const question = text.trim()
    if (!question || loadingRef.current) return
    const generation = generationRef.current
    const uid = ++counterRef.current
    loadingRef.current = true
    setError('')
    setAuthRequired(false)
    setLoading(true)
    setMessages((prev) => [...prev, { id: `u-${uid}`, role: 'user', content: question }])
    try {
      const result = await askAi(question, sessionIdRef.current)
      if (generation !== generationRef.current) return
      sessionIdRef.current = result.sessionId
      setSessionId(result.sessionId)
      setMessages((prev) => [
        ...prev,
        {
          id: `a-${result.messageId}`,
          role: 'assistant',
          content: result.answer,
          citations: result.citations,
          refused: result.refused,
        },
      ])
    } catch (err) {
      if (generation !== generationRef.current) return
      if (axios.isAxiosError(err) && err.response?.status === 401) setAuthRequired(true)
      else setError(getErrorMessage(err))
    } finally {
      if (generation === generationRef.current) {
        loadingRef.current = false
        setLoading(false)
      }
    }
  }, [])

  return { messages, loading, error, authRequired, sessionId, send, startNew }
}
