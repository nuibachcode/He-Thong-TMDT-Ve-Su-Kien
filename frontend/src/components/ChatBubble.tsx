import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useSharedChat } from '../features/chat/chat-context'
import ChatCarousel from './ChatCarousel'

const suggestions = ['Tour Đà Lạt 3 ngày và 4 ngày khác nhau thế nào?', 'Huỷ tour trước 5 ngày có được hoàn tiền không?']

const PANEL_ID = 'chat-bubble-panel'

export default function ChatBubble() {
  const { pathname } = useLocation()
  const { messages, loading, error, send, startNew } = useSharedChat()
  const [open, setOpen] = useState(false)
  const [input, setInput] = useState('')
  const bubbleRef = useRef<HTMLButtonElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const listRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (open) inputRef.current?.focus()
  }, [open])

  useEffect(() => {
    const el = listRef.current
    if (open && el) el.scrollTop = el.scrollHeight
  }, [open, messages, loading])

  const onChatPage = pathname === '/chat' || pathname.startsWith('/chat/')
  const [wasOnChatPage, setWasOnChatPage] = useState(onChatPage)
  if (wasOnChatPage !== onChatPage) {
    setWasOnChatPage(onChatPage)
    if (onChatPage) setOpen(false)
  }

  const close = () => {
    setOpen(false)
    bubbleRef.current?.focus()
  }

  if (onChatPage) return null

  const submit = (text: string) => {
    if (!text.trim() || loading) return
    setInput('')
    void send(text)
  }

  return (
    <div className="fixed bottom-4 right-4 z-30" onKeyDown={(e) => e.key === 'Escape' && open && close()}>
      {open && (
        <section
          id={PANEL_ID}
          role="dialog"
          aria-label="Trợ lý AI TicketGo"
          className="fixed inset-x-2 bottom-20 top-20 flex flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl sm:inset-x-auto sm:right-4 sm:top-auto sm:h-[32rem] sm:max-h-[calc(100dvh-7rem)] sm:w-96"
        >
          <header className="flex items-center gap-2 bg-brand-600 px-4 py-3 text-white">
            <strong className="flex-1 text-sm">Trợ lý AI</strong>
            <button type="button" onClick={startNew} className="rounded px-2 py-1 text-xs hover:bg-brand-700">
              Mới
            </button>
            <Link to="/chat" onClick={() => setOpen(false)} className="rounded px-2 py-1 text-xs hover:bg-brand-700">
              Mở rộng ↗
            </Link>
            <button type="button" onClick={close} aria-label="Đóng trợ lý AI" className="rounded px-2 py-1 hover:bg-brand-700">
              ✕
            </button>
          </header>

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
                {m.role === 'assistant' && <ChatCarousel citations={m.citations} refused={m.refused} compact />}
              </div>
            ))}
            {loading && <p className="text-sm text-slate-500">Trợ lý đang tìm trong dữ liệu...</p>}
            {error && <p className="text-sm text-rose-600">{error}</p>}
          </div>

          {messages.length <= 1 && (
            <div className="flex flex-wrap gap-2 px-3 pb-2">
              {suggestions.map((s) => (
                <button
                  key={s}
                  type="button"
                  onClick={() => submit(s)}
                  className="rounded-full border border-slate-300 px-2.5 py-1 text-xs text-slate-600 hover:bg-slate-100"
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
        </section>
      )}

      <button
        ref={bubbleRef}
        type="button"
        onClick={() => (open ? close() : setOpen(true))}
        aria-label={open ? 'Đóng trợ lý AI' : 'Mở trợ lý AI'}
        aria-expanded={open}
        aria-controls={PANEL_ID}
        className="relative z-10 grid size-14 place-items-center rounded-full bg-brand-600 text-2xl text-white shadow-lg hover:bg-brand-700"
      >
        {open ? '✕' : '💬'}
      </button>
    </div>
  )
}
