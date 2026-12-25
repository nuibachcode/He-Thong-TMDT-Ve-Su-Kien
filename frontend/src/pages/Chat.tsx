import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { useAuth } from '../features/auth/auth-context'
import {
  askAi,
  deleteChatSession,
  getChatMessages,
  getErrorMessage,
  listChatSessions,
  sendFeedback,
} from '../lib/api'
import type { ChatSession, Citation } from '../lib/api'
import { useConfirm } from '../lib/confirm-context'
import { formatDateTime } from '../lib/format'
import { itemTypeLabel } from '../lib/labels'

type Message = {
  id: string
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  messageId?: number
  meta?: string
}

const WELCOME: Message = {
  id: 'welcome',
  role: 'assistant',
  content:
    'Xin chào! Mình là trợ lý của TicketGo. Bạn có thể hỏi về giá, lịch khởi hành, chính sách hủy vé hoặc so sánh các tour.',
}

const suggestions = [
  'Tour Đà Lạt 3 ngày và 4 ngày khác nhau thế nào?',
  'Tour đã thanh toán có hủy được không?',
  'Tour Phú Quốc có bao gồm vé máy bay không?',
]

export default function Chat() {
  const { user, loading } = useAuth()
  const location = useLocation()

  if (loading) {
    return <p className="mx-auto max-w-5xl px-4 py-16 text-center text-sm text-slate-500">Đang tải...</p>
  }
  if (!user) {
    // The assistant keeps a history per account, so it needs to know who is asking.
    return (
      <div className="mx-auto max-w-xl px-4 py-16 text-center">
        <div className="mx-auto grid size-14 place-items-center rounded-2xl bg-brand-50 text-2xl">💬</div>
        <h1 className="mt-4 text-2xl font-bold text-slate-900">Trợ lý AI của TicketGo</h1>
        <p className="mt-2 text-sm text-slate-600">
          Đăng nhập để hỏi về giá vé, lịch khởi hành, chính sách hủy và nhận gợi ý phù hợp. Các cuộc trò chuyện được lưu lại
          trong tài khoản để bạn xem lại bất cứ lúc nào.
        </p>
        <div className="mt-6 flex justify-center gap-3">
          <Link
            to="/login"
            state={{ from: location.pathname + location.search }}
            className="rounded-lg bg-brand-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-brand-700"
          >
            Đăng nhập
          </Link>
          <Link
            to="/register"
            className="rounded-lg border border-slate-300 px-5 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
          >
            Tạo tài khoản
          </Link>
        </div>
      </div>
    )
  }
  return <ChatRoom isAdmin={user.role === 'ADMIN'} />
}

function ChatRoom({ isAdmin }: { isAdmin: boolean }) {
  const { confirm, prompt } = useConfirm()
  const [messages, setMessages] = useState<Message[]>([WELCOME])
  const [input, setInput] = useState('')
  const [sessionId, setSessionId] = useState<number | undefined>()
  const [sessions, setSessions] = useState<ChatSession[]>([])
  const [votes, setVotes] = useState<Record<number, number>>({})
  const [thinking, setThinking] = useState(false)
  const [error, setError] = useState('')
  const [params] = useSearchParams()
  const askedFromLink = useRef(false)
  const bottom = useRef<HTMLDivElement>(null)

  const refreshSessions = () => {
    listChatSessions()
      .then(setSessions)
      .catch(() => {})
  }

  useEffect(() => {
    refreshSessions()
  }, [])

  useEffect(() => {
    bottom.current?.scrollIntoView?.({ behavior: 'smooth', block: 'end' })
  }, [messages, thinking])

  const loadSession = async (id: number) => {
    setError('')
    try {
      const rows = await getChatMessages(id)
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
      setError(getErrorMessage(err))
    }
  }

  const startNew = () => {
    setSessionId(undefined)
    setError('')
    setMessages([WELCOME])
  }

  const remove = async (id: number) => {
    const ok = await confirm({
      title: 'Xoá cuộc trò chuyện này?',
      message: 'Toàn bộ tin nhắn trong cuộc trò chuyện sẽ bị xoá và không xem lại được nữa.',
      confirmLabel: 'Xoá',
    })
    if (!ok) return
    try {
      await deleteChatSession(id)
      if (id === sessionId) startNew()
      refreshSessions()
    } catch (err) {
      setError(getErrorMessage(err))
    }
  }

  const send = async (text: string) => {
    const question = text.trim()
    if (!question || thinking) return
    setInput('')
    setError('')
    setMessages((prev) => [...prev, { id: `u-${Date.now()}`, role: 'user', content: question }])
    setThinking(true)
    try {
      const result = await askAi(question, sessionId)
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
          // Model and timing are only useful to the admin who watches AI quality.
          meta: isAdmin
            ? `${result.provider} · ${result.latencyMs} ms${result.fallback ? ' · dự phòng' : ''}`
            : undefined,
        },
      ])
    } catch (err) {
      setError(getErrorMessage(err))
    } finally {
      setThinking(false)
    }
  }

  // A link like /chat?q=... asks that question right away (once, even in React strict mode).
  useEffect(() => {
    const question = params.get('q')
    if (!question || askedFromLink.current) return
    askedFromLink.current = true
    void send(question)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [params])

  // A link like /chat?session=12 opens that conversation (the floating chat's expand button uses it).
  const openedFromLink = useRef(false)
  useEffect(() => {
    const id = Number(params.get('session'))
    if (!Number.isInteger(id) || id <= 0 || openedFromLink.current) return
    openedFromLink.current = true
    void loadSession(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [params])

  const vote = async (messageId: number, rating: number) => {
    let comment: string | undefined
    if (rating < 0) {
      const text = await prompt({
        title: 'Câu trả lời chưa tốt ở đâu?',
        message: 'Góp ý giúp đội ngũ cải thiện trợ lý. Người quản trị không thấy bạn là ai.',
        label: 'Góp ý (không bắt buộc)',
        placeholder: 'Ví dụ: Giá vé không đúng, thiếu lịch khởi hành...',
        confirmLabel: 'Gửi đánh giá',
        tone: 'primary',
      })
      if (text === null) return
      comment = text || undefined
    }
    try {
      await sendFeedback(messageId, rating, comment)
      setVotes((prev) => ({ ...prev, [messageId]: rating }))
    } catch (err) {
      setError(getErrorMessage(err))
    }
  }

  return (
    <div className="mx-auto grid max-w-6xl gap-6 px-4 py-8 lg:grid-cols-[260px_1fr]">
      <aside className="order-2 lg:order-1">
        <button
          type="button"
          onClick={startNew}
          className="w-full rounded-xl bg-brand-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-brand-700"
        >
          + Cuộc trò chuyện mới
        </button>
        <p className="mt-5 text-xs font-semibold uppercase tracking-wide text-slate-400">Lịch sử</p>
        <ul className="mt-2 max-h-[60vh] space-y-1 overflow-y-auto">
          {sessions.length === 0 && <li className="text-sm text-slate-500">Chưa có cuộc trò chuyện nào.</li>}
          {sessions.map((s) => (
            <li key={s.id} className="group flex items-start gap-1">
              <button
                onClick={() => loadSession(s.id)}
                className={`min-w-0 flex-1 rounded-lg px-3 py-2 text-left text-sm transition ${
                  s.id === sessionId ? 'bg-brand-50 text-brand-800' : 'text-slate-700 hover:bg-slate-100'
                }`}
              >
                <span className="block truncate font-medium">{s.title}</span>
                <span className="block text-xs text-slate-400">{formatDateTime(s.updatedAt)}</span>
              </button>
              <button
                onClick={() => remove(s.id)}
                aria-label={`Xoá cuộc trò chuyện ${s.title}`}
                title="Xoá"
                className="mt-1 rounded-lg px-2 py-1 text-slate-300 hover:bg-rose-50 hover:text-rose-600"
              >
                ✕
              </button>
            </li>
          ))}
        </ul>
      </aside>

      <section className="order-1 flex min-w-0 flex-col lg:order-2">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Trợ lý AI</h1>
          <p className="mt-1 text-sm text-slate-600">
            Hỏi về giá vé, lịch khởi hành hay chính sách hủy. Câu trả lời luôn kèm nguồn để bạn kiểm tra.
          </p>
        </div>

        <div className="mt-5 min-h-[360px] flex-1 space-y-4 rounded-2xl border border-slate-200 bg-white p-4">
          {messages.map((message) => (
            <div key={message.id} className={message.role === 'user' ? 'text-right' : ''}>
              <div
                className={`inline-block max-w-[85%] whitespace-pre-line rounded-2xl px-4 py-2 text-left text-sm ${
                  message.role === 'user' ? 'bg-brand-600 text-white' : 'bg-slate-100 text-slate-800'
                }`}
              >
                {message.content}
              </div>

              {message.citations && message.citations.length > 0 && (
                <div className="mt-2 flex flex-wrap gap-2">
                  {message.citations.map((citation) =>
                    citation.url ? (
                      <Link
                        key={`${citation.sourceType}-${citation.sourceId}-${citation.title}`}
                        to={citation.url}
                        className="rounded-full bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-700 ring-1 ring-brand-100 hover:bg-brand-100"
                      >
                        {itemTypeLabel(citation.sourceType)}: {citation.title} →
                      </Link>
                    ) : (
                      <span
                        key={`${citation.sourceType}-${citation.sourceId}-${citation.title}`}
                        className="rounded-full bg-slate-100 px-2.5 py-1 text-xs text-slate-600 ring-1 ring-slate-200"
                      >
                        {itemTypeLabel(citation.sourceType)}: {citation.title}
                      </span>
                    ),
                  )}
                </div>
              )}

              {message.role === 'assistant' && message.messageId && (
                <div className="mt-2 flex items-center gap-3 text-xs text-slate-500">
                  {message.meta && <span>{message.meta}</span>}
                  {votes[message.messageId] ? (
                    <span className="text-slate-400">Cảm ơn bạn đã đánh giá</span>
                  ) : (
                    <>
                      <button onClick={() => vote(message.messageId as number, 1)} className="hover:text-emerald-600">
                        👍 Hữu ích
                      </button>
                      <button onClick={() => vote(message.messageId as number, -1)} className="hover:text-rose-600">
                        👎 Chưa đúng
                      </button>
                    </>
                  )}
                </div>
              )}
            </div>
          ))}
          {thinking && <p className="text-sm text-slate-500">Trợ lý đang tìm trong dữ liệu...</p>}
          {error && <p className="text-sm text-rose-600">{error}</p>}
          <div ref={bottom} />
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          {suggestions.map((suggestion) => (
            <button
              key={suggestion}
              onClick={() => send(suggestion)}
              className="rounded-full border border-slate-300 px-3 py-1.5 text-xs text-slate-600 hover:bg-slate-100"
            >
              {suggestion}
            </button>
          ))}
        </div>

        <form
          className="mt-3 flex gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            send(input)
          }}
        >
          <input
            value={input}
            maxLength={1000}
            onChange={(e) => setInput(e.target.value)}
            placeholder="Hỏi về tour, vé, chính sách..."
            className="flex-1 rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none focus:border-brand-500"
          />
          <button
            disabled={thinking}
            className="rounded-xl bg-brand-600 px-5 py-3 font-semibold text-white hover:bg-brand-700 disabled:opacity-60"
          >
            Gửi
          </button>
        </form>
      </section>
    </div>
  )
}
