import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '../features/auth/auth-context'
import { useBubbleChat } from '../features/chat/use-bubble-chat'
import ChatCarousel from './ChatCarousel'

const suggestions = [
  'Tour nào đang có giá tốt?',
  'Huỷ tour trước 5 ngày có được hoàn tiền không?',
  'Gợi ý sự kiện sắp diễn ra',
]

const PANEL_ID = 'chat-bubble-panel'

function LoginPrompt({ from, message }: { from: string; message: string }) {
  const linkRef = useRef<HTMLAnchorElement>(null)
  useEffect(() => {
    linkRef.current?.focus()
  }, [])
  return (
    <div className="flex flex-1 flex-col items-center justify-center gap-3 p-6 text-center">
      <p className="text-sm text-slate-700">{message}</p>
      <Link
        ref={linkRef}
        to="/login"
        state={{ from }}
        className="rounded-xl bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700"
      >
        Đăng nhập
      </Link>
    </div>
  )
}

export default function ChatBubble() {
  const { pathname, search } = useLocation()
  const { user } = useAuth()
  const { messages, loading, error, authRequired, sessionId, send, startNew } = useBubbleChat()
  const [open, setOpen] = useState(false)
  const [input, setInput] = useState('')
  const bubbleRef = useRef<HTMLButtonElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const listRef = useRef<HTMLDivElement>(null)

  const onChatPage = pathname === '/chat' || pathname.startsWith('/chat/')
  const showPanel = open && !onChatPage

  // Close the panel when entering /chat so it is closed again when the user comes back.
  const [wasOnChatPage, setWasOnChatPage] = useState(onChatPage)
  if (wasOnChatPage !== onChatPage) {
    setWasOnChatPage(onChatPage)
    if (onChatPage) setOpen(false)
  }

  useEffect(() => {
    if (showPanel && user) inputRef.current?.focus()
  }, [showPanel, user])

  useEffect(() => {
    const el = listRef.current
    if (showPanel && el) el.scrollTop = el.scrollHeight
  }, [showPanel, messages, loading, error, authRequired])

  useEffect(() => {
    if (!showPanel) return
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Escape' || e.defaultPrevented) return
      const target = e.target as Node | null
      const inside =
        target === document.body ||
        !!(target && (document.getElementById(PANEL_ID)?.contains(target) || bubbleRef.current?.contains(target)))
      if (!inside) return
      setOpen(false)
      bubbleRef.current?.focus()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [showPanel])

  if (onChatPage) return null

  const close = () => {
    setOpen(false)
    bubbleRef.current?.focus()
  }

  const submit = (text: string) => {
    if (!text.trim() || loading) return
    setInput('')
    void send(text)
  }

  const from = pathname + search
  const needLogin = !user || authRequired

  return (
    <div className="fixed bottom-4 right-4 z-30">
      {showPanel && (
        <section
          id={PANEL_ID}
          role="dialog"
          aria-label="Trợ lý AI TicketGo"
          className="fixed inset-x-2 bottom-20 flex h-[calc(100dvh-7rem)] max-h-[calc(100dvh-6rem)] flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl sm:inset-x-auto sm:right-4 sm:h-[32rem] sm:max-h-[calc(100dvh-7rem)] sm:w-96"
        >
          <header className="flex items-center gap-2 bg-brand-600 px-4 py-3 text-white">
            <strong className="flex-1 text-sm">Trợ lý AI</strong>
            {user && (
              <>
                <button type="button" onClick={startNew} className="rounded px-2 py-1 text-xs hover:bg-brand-700">
                  Mới
                </button>
                <Link
                  to={sessionId ? `/chat?session=${sessionId}` : '/chat'}
                  className="rounded px-2 py-1 text-xs hover:bg-brand-700"
                >
                  Mở rộng ↗
                </Link>
              </>
            )}
            <button type="button" onClick={close} aria-label="Đóng trợ lý AI" className="rounded px-2 py-1 hover:bg-brand-700">
              ✕
            </button>
          </header>

          {needLogin ? (
            <LoginPrompt
              from={from}
              message={
                user
                  ? 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại để trò chuyện với trợ lý AI.'
                  : 'Đăng nhập để trò chuyện với trợ lý AI và nhận gợi ý tour, sự kiện phù hợp.'
              }
            />
          ) : (
            <>
              <div ref={listRef} className="flex-1 space-y-3 overflow-y-auto p-3">
                {messages.map((m) => (
                  <div key={m.id} className={m.role === 'user' ? 'text-right' : ''}>
                    <div
                      className={`inline-block max-w-[90%] whitespace-pre-line rounded-2xl px-3 py-2 text-left text-sm ${
                        m.role === 'user' ? 'bg-brand-600 text-white' : 'bg-slate-100 text-slate-800'
                      }`}
                    >
                      {m.content}
                    </div>
                    {m.role === 'assistant' && <ChatCarousel citations={m.citations} refused={m.refused} />}
                  </div>
                ))}
                {loading && <p className="text-sm text-slate-500">Trợ lý đang tìm trong dữ liệu...</p>}
                {error && (
                  <p role="alert" className="text-sm text-rose-600">
                    {error}
                  </p>
                )}
              </div>

              {messages.length <= 1 && (
                <div className="flex flex-wrap gap-2 px-3 pb-2">
                  {suggestions.map((s) => (
                    <button
                      key={s}
                      type="button"
                      onClick={() => submit(s)}
                      disabled={loading}
                      className="rounded-full border border-slate-300 px-2.5 py-1 text-xs text-slate-600 hover:bg-slate-100 disabled:opacity-60"
                    >
                      {s}
                    </button>
                  ))}
                </div>
              )}

              <form
                className="flex gap-2 border-t border-slate-200 p-3"
                onSubmit={(e) => {
                  e.preventDefault()
                  submit(input)
                }}
              >
                <input
                  ref={inputRef}
                  value={input}
                  onChange={(e) => setInput(e.target.value)}
                  placeholder="Hỏi về tour, vé, chính sách..."
                  aria-label="Nội dung câu hỏi"
                  className="min-w-0 flex-1 rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-brand-500"
                />
                <button
                  disabled={loading}
                  className="rounded-xl bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700 disabled:opacity-60"
                >
                  Gửi
                </button>
              </form>
            </>
          )}
        </section>
      )}

      <button
        ref={bubbleRef}
        type="button"
        onClick={() => (showPanel ? close() : setOpen(true))}
        aria-label={showPanel ? 'Đóng trợ lý AI' : 'Mở trợ lý AI'}
        aria-expanded={showPanel}
        aria-controls={PANEL_ID}
        className="relative z-10 grid size-14 place-items-center rounded-full bg-brand-600 text-2xl text-white shadow-lg hover:bg-brand-700"
      >
        {showPanel ? '✕' : '💬'}
      </button>
    </div>
  )
}
