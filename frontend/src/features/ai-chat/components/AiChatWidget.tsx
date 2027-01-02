import {
  AlertCircle,
  Bot,
  Eraser,
  Minus,
  RotateCcw,
  Scale,
  Send,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react'
import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import {
  DEFAULT_QUICK_QUESTIONS,
  clearAiConversation,
  compareAiProducts,
  fetchAiConfig,
  sendAiChatMessage,
  startNewAiConversation,
} from '../api'
import type { AiChatConfig, ChatMessageItem, RecommendedProduct } from '../types'
import '../aiChat.css'
import { AiComparisonTable } from './AiComparisonTable'
import { AiProductCard } from './AiProductCard'
import { MarkdownText } from './MarkdownText'
import { ZaloConsultButton } from './ZaloConsultButton'

const STORAGE_KEY = 'laptopstore_ai_chat_state_v1'

interface PersistedChatState {
  sessionId: string | null
  messages: ChatMessageItem[]
}

function readPersistedState(): PersistedChatState {
  try {
    if (typeof sessionStorage === 'undefined' || typeof sessionStorage.getItem !== 'function') {
      return { sessionId: null, messages: [] }
    }
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return { sessionId: null, messages: [] }
    const parsed = JSON.parse(raw) as Partial<PersistedChatState>
    return {
      sessionId: typeof parsed.sessionId === 'string' ? parsed.sessionId : null,
      messages: Array.isArray(parsed.messages) ? parsed.messages.slice(-30) : [],
    }
  } catch {
    return { sessionId: null, messages: [] }
  }
}

function writePersistedState(state: PersistedChatState) {
  try {
    if (typeof sessionStorage === 'undefined' || typeof sessionStorage.setItem !== 'function') {
      return
    }
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify({
      sessionId: state.sessionId,
      messages: state.messages.slice(-30),
    }))
  } catch {
    // Ignore storage quota or privacy-mode restrictions
  }
}

function formatMessageTime(iso: string): string {
  try {
    const date = new Date(iso)
    if (Number.isNaN(date.getTime())) return ''
    return date.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
  } catch {
    return ''
  }
}

function createLocalId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `msg-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

const DEFAULT_CONFIG: AiChatConfig = {
  enabled: true,
  aiConfigured: false,
  assistantName: 'Laptop AI Assistant',
  assistantSubtitle: 'Trợ lý tư vấn laptop thông minh',
  maxMessageLength: 1200,
  quickQuestions: DEFAULT_QUICK_QUESTIONS,
  zalo: {
    available: false,
    url: null,
    phone: null,
    displayName: 'Nhân viên tư vấn LaptopStore',
    buttonLabel: 'Liên hệ nhân viên tư vấn qua Zalo',
  },
}

export function AiChatWidget() {
  const initial = useRef<PersistedChatState | null>(null)
  if (!initial.current) {
    initial.current = readPersistedState()
  }

  const [config, setConfig] = useState<AiChatConfig>(DEFAULT_CONFIG)
  const [configLoaded, setConfigLoaded] = useState(false)
  const [configReachable, setConfigReachable] = useState<boolean | null>(null)
  const [open, setOpen] = useState(false)
  const [unreadCount, setUnreadCount] = useState(1)
  const [sessionId, setSessionId] = useState<string | null>(initial.current.sessionId)
  const [messages, setMessages] = useState<ChatMessageItem[]>(initial.current.messages)
  const [input, setInput] = useState('')
  const [sending, setSending] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [lastFailedPrompt, setLastFailedPrompt] = useState<string | null>(null)
  const [showQuickDrawer, setShowQuickDrawer] = useState(false)

  const openRef = useRef(open)
  openRef.current = open

  const messagesEndRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)

  // Avoid overlapping DemoControlBar when mock mode is enabled
  const hasDemoBar = isModuleMockEnabled('auth')

  useEffect(() => {
    let active = true
    fetchAiConfig()
      .then(data => {
        if (!active) return
        setConfig(data)
        setConfigReachable(true)
        setConfigLoaded(true)
      })
      .catch(() => {
        if (!active) return
        setConfigReachable(false)
        setConfigLoaded(true)
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    if (!open) return
    const handleEscape = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false)
    }
    window.addEventListener('keydown', handleEscape)
    return () => window.removeEventListener('keydown', handleEscape)
  }, [open])

  useEffect(() => {
    const el = inputRef.current
    if (!el) return
    el.style.height = 'auto'
    el.style.height = `${Math.min(el.scrollHeight, 96)}px`
  }, [input, open])

  useEffect(() => {
    writePersistedState({ sessionId, messages })
  }, [sessionId, messages])

  useEffect(() => {
    if (open) {
      setUnreadCount(0)
      messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' })
    }
  }, [open, messages.length, sending])

  if (configLoaded && !config.enabled) {
    return null
  }

  const quickQuestions = config.quickQuestions?.length ? config.quickQuestions : DEFAULT_QUICK_QUESTIONS
  const maxLen = config.maxMessageLength || 1200

  const handleToggle = () => {
    setOpen(prev => {
      const next = !prev
      if (next) {
        setUnreadCount(0)
        setTimeout(() => inputRef.current?.focus(), 60)
      }
      return next
    })
  }

  const handleSend = async (overrideText?: string) => {
    const text = (overrideText ?? input).trim()
    if (!text || sending) return
    if (text.length > maxLen) {
      setErrorMessage(`Tin nhắn tối đa ${maxLen} ký tự.`)
      return
    }

    setErrorMessage(null)
    setLastFailedPrompt(null)
    setShowQuickDrawer(false)
    if (overrideText === undefined) {
      setInput('')
    }

    const userMsg: ChatMessageItem = {
      id: createLocalId(),
      role: 'user',
      content: text,
      timestamp: new Date().toISOString(),
    }
    setMessages(prev => [...prev, userMsg])
    setSending(true)

    try {
      const res = await sendAiChatMessage({ sessionId, message: text })
      setSessionId(res.sessionId)
      const aiMsg: ChatMessageItem = {
        id: createLocalId(),
        role: 'assistant',
        content: res.message,
        timestamp: res.timestamp || new Date().toISOString(),
        providerStatus: res.providerStatus,
        recommendations: res.recommendations,
        comparison: res.comparison,
        handoff: res.handoff,
        suggestedFollowUps: res.suggestedFollowUps,
      }
      setMessages(prev => [...prev, aiMsg])
      if (!openRef.current) {
        setUnreadCount(c => c + 1)
      }
    } catch (err) {
      const normalized = normalizeApiError(err)
      setErrorMessage(normalized.message || 'Không thể kết nối trợ lý AI. Vui lòng thử lại.')
      setLastFailedPrompt(text)
    } finally {
      setSending(false)
    }
  }

  const handleCompareGroup = async (products: RecommendedProduct[]) => {
    if (products.length < 2 || sending) return
    const variantIds = products.slice(0, 3).map(p => p.variantId)
    const names = products.slice(0, 2).map(p => `${p.name} (${p.sku})`).join(' và ')

    setErrorMessage(null)
    const userMsg: ChatMessageItem = {
      id: createLocalId(),
      role: 'user',
      content: `So sánh chi tiết ${names}`,
      timestamp: new Date().toISOString(),
    }
    setMessages(prev => [...prev, userMsg])
    setSending(true)

    try {
      const res = await compareAiProducts({ sessionId, variantIds })
      const aiMsg: ChatMessageItem = {
        id: createLocalId(),
        role: 'assistant',
        content: `Mình đã tổng hợp bảng so sánh thông số thực tế giữa các mẫu laptop bạn chọn:\n\n${res.recommendation}`,
        timestamp: new Date().toISOString(),
        comparison: res.comparison,
        handoff: res.handoff,
      }
      setMessages(prev => [...prev, aiMsg])
    } catch (err) {
      setErrorMessage(normalizeApiError(err).message)
    } finally {
      setSending(false)
    }
  }

  const handleNewConversation = async () => {
    if (sending) return
    setErrorMessage(null)
    setLastFailedPrompt(null)
    setShowQuickDrawer(false)
    try {
      const created = await startNewAiConversation(sessionId)
      setSessionId(created.sessionId)
      setMessages([
        {
          id: createLocalId(),
          role: 'assistant',
          content: created.welcomeMessage,
          timestamp: created.createdAt || new Date().toISOString(),
        },
      ])
    } catch {
      setSessionId(null)
      setMessages([])
    }
  }

  const handleClearHistory = async () => {
    if (sending) return
    const currentId = sessionId
    setMessages([])
    setSessionId(null)
    setErrorMessage(null)
    setLastFailedPrompt(null)
    if (currentId) {
      await clearAiConversation(currentId).catch(() => {})
    }
  }

  const handleKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      void handleSend()
    }
  }

  const handleProductNavigate = () => {
    // On small mobile screens, minimize window so user sees the product detail page while keeping chat intact
    if (typeof window !== 'undefined' && window.innerWidth < 768) {
      setOpen(false)
    }
  }

  const bottomClass = hasDemoBar ? 'bottom-16' : 'bottom-4 sm:bottom-5'
  const panelHeightClass = hasDemoBar
    ? 'h-[min(calc(100dvh-var(--store-header,104px)-9rem),540px)]'
    : 'h-[min(calc(100dvh-var(--store-header,104px)-6rem),580px)]'
  const isOnline = configReachable !== false

  return (
    <div className={`fixed right-3 sm:right-5 ${bottomClass} z-50 flex flex-col items-end`}>
      {/* Chat Window */}
      {open && (
        <section
          aria-label="Cửa sổ trò chuyện Laptop AI Assistant"
          className={`ai-chat-panel-enter mb-3 flex ${panelHeightClass} w-[min(calc(100vw-1.5rem),420px)] flex-col overflow-hidden rounded-2xl border border-slate-200/90 bg-white shadow-2xl shadow-slate-900/20`}
        >
          {/* Header */}
          <header className="flex items-center justify-between gap-2 bg-gradient-to-r from-[#081224] via-[#0f2140] to-[#143060] px-4 py-3 text-white">
            <div className="flex min-w-0 items-center gap-2.5">
              <div className="relative flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-gradient-to-br from-blue-500 to-sky-400 text-white shadow-md shadow-blue-500/30">
                <Bot size={20} />
                <span
                  className={`absolute -right-0.5 -bottom-0.5 h-3 w-3 rounded-full border-2 border-[#081224] ${isOnline ? 'bg-emerald-400' : 'bg-amber-400'}`}
                  title={isOnline ? 'Online' : 'Chưa kết nối máy chủ AI'}
                />
              </div>
              <div className="min-w-0">
                <div className="flex items-center gap-1.5">
                  <h2 className="truncate text-sm font-extrabold tracking-tight">{config.assistantName}</h2>
                  <span
                    className={`inline-flex items-center gap-1 rounded-full px-1.5 py-0.5 text-[10px] font-bold ${
                      isOnline ? 'bg-emerald-500/20 text-emerald-300' : 'bg-amber-500/20 text-amber-200'
                    }`}
                  >
                    <span className={`h-1.5 w-1.5 rounded-full ${isOnline ? 'bg-emerald-400' : 'bg-amber-400'}`} />
                    {isOnline ? 'Online' : 'Ngoại tuyến'}
                  </span>
                </div>
                <p className="truncate text-[11px] text-sky-200/90">{config.assistantSubtitle}</p>
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-0.5">
              <button
                type="button"
                onClick={() => void handleNewConversation()}
                title="Bắt đầu cuộc hội thoại mới"
                aria-label="Bắt đầu cuộc hội thoại mới"
                className="rounded-lg p-1.5 text-slate-300 transition hover:bg-white/10 hover:text-white cursor-pointer"
              >
                <RotateCcw size={15} />
              </button>
              <button
                type="button"
                onClick={() => void handleClearHistory()}
                title="Xóa lịch sử chat"
                aria-label="Xóa lịch sử chat"
                className="rounded-lg p-1.5 text-slate-300 transition hover:bg-white/10 hover:text-white cursor-pointer"
              >
                <Trash2 size={15} />
              </button>
              <button
                type="button"
                onClick={() => setOpen(false)}
                title="Thu nhỏ"
                aria-label="Thu nhỏ cửa sổ chat"
                className="rounded-lg p-1.5 text-slate-300 transition hover:bg-white/10 hover:text-white cursor-pointer"
              >
                <Minus size={16} />
              </button>
              <button
                type="button"
                onClick={() => setOpen(false)}
                title="Đóng"
                aria-label="Đóng cửa sổ chat"
                className="rounded-lg p-1.5 text-slate-300 transition hover:bg-white/10 hover:text-white cursor-pointer"
              >
                <X size={16} />
              </button>
            </div>
          </header>

          {/* Chat Body */}
          <div className="flex-1 space-y-3 overflow-y-auto bg-slate-50/90 px-3.5 py-3.5">
            {messages.length === 0 && (
              <div className="space-y-3">
                {/* Welcome Bubble */}
                <div className="flex items-start gap-2">
                  <div className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-blue-600 text-white">
                    <Sparkles size={14} />
                  </div>
                  <div className="rounded-2xl rounded-tl-sm border border-slate-200 bg-white px-3.5 py-2.5 text-[13px] text-slate-700 shadow-xs">
                    <p className="font-bold text-slate-900">Xin chào! Mình là {config.assistantName}.</p>
                    <p className="mt-1 leading-relaxed">
                      Hãy cho mình biết <strong>nhu cầu sử dụng</strong> và <strong>ngân sách dự kiến</strong>, mình sẽ
                      phân tích và gợi ý đúng mẫu laptop thực tế đang có tại LaptopStore nhé!
                    </p>
                  </div>
                </div>

                {/* Quick Questions Grid */}
                <div className="rounded-xl border border-slate-200/80 bg-white p-3 shadow-xs">
                  <p className="mb-2 text-[11px] font-bold tracking-wide text-slate-500 uppercase">
                    Câu hỏi gợi ý nhanh
                  </p>
                  <div className="flex flex-wrap gap-1.5">
                    {quickQuestions.map(q => (
                      <button
                        key={q}
                        type="button"
                        disabled={sending}
                        onClick={() => void handleSend(q)}
                        className="rounded-full border border-blue-200 bg-blue-50/60 px-2.5 py-1 text-left text-[11px] font-semibold text-blue-800 transition hover:border-blue-400 hover:bg-blue-600 hover:text-white disabled:opacity-50 cursor-pointer"
                      >
                        {q}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            )}

            {/* Message History */}
            {messages.map(msg => {
              const isUser = msg.role === 'user'
              const recs = msg.recommendations ?? []
              const showCompareBtn = !isUser && recs.length >= 2 && !msg.comparison

              return (
                <div key={msg.id} className={`flex flex-col ${isUser ? 'items-end' : 'items-start'}`}>
                  <div className={`flex max-w-[92%] items-end gap-2 ${isUser ? 'flex-row-reverse' : 'flex-row'}`}>
                    {!isUser && (
                      <div className="mb-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[#081224] text-sky-400">
                        <Bot size={14} />
                      </div>
                    )}
                    <div
                      className={
                        isUser
                          ? 'rounded-2xl rounded-br-sm bg-blue-600 px-3.5 py-2.5 text-white shadow-xs'
                          : 'rounded-2xl rounded-bl-sm border border-slate-200 bg-white px-3.5 py-2.5 text-slate-800 shadow-xs'
                      }
                    >
                      <MarkdownText content={msg.content} inverse={isUser} />
                    </div>
                  </div>

                  {/* Timestamp */}
                  <span className={`mt-1 text-[10px] text-slate-400 ${isUser ? 'pr-1' : 'pl-9'}`}>
                    {formatMessageTime(msg.timestamp)}
                  </span>

                  {/* Recommended Products */}
                  {!isUser && recs.length > 0 && !msg.comparison && (
                    <div className="mt-2 w-full space-y-2 pl-9">
                      {recs.map(product => (
                        <AiProductCard
                          key={`${msg.id}-${product.variantId}`}
                          product={product}
                          onNavigate={handleProductNavigate}
                        />
                      ))}
                      {showCompareBtn && (
                        <button
                          type="button"
                          disabled={sending}
                          onClick={() => void handleCompareGroup(recs)}
                          className="inline-flex w-full items-center justify-center gap-1.5 rounded-xl border border-blue-200 bg-blue-50 px-3 py-2 text-xs font-bold text-blue-700 transition hover:bg-blue-600 hover:text-white disabled:opacity-50 cursor-pointer"
                        >
                          <Scale size={14} />
                          <span>So sánh chi tiết các mẫu laptop này</span>
                        </button>
                      )}
                    </div>
                  )}

                  {/* Product Comparison Table */}
                  {!isUser && msg.comparison && (
                    <div className="mt-2 w-full pl-9">
                      <AiComparisonTable comparison={msg.comparison} onNavigate={handleProductNavigate} />
                    </div>
                  )}

                  {/* Automatic Zalo Handoff Card */}
                  {!isUser && msg.handoff?.recommended && (
                    <div className="mt-2 w-full pl-9">
                      <div className="rounded-xl border border-sky-200 bg-sky-50/70 p-2.5">
                        <ZaloConsultButton
                          url={msg.handoff.zaloUrl ?? config.zalo.url}
                          phone={msg.handoff.zaloPhone ?? config.zalo.phone}
                          label={msg.handoff.buttonLabel || config.zalo.buttonLabel}
                          note={msg.handoff.message}
                        />
                      </div>
                    </div>
                  )}

                  {/* Suggested Follow-up Chips on Latest AI Message */}
                  {!isUser &&
                    msg.suggestedFollowUps &&
                    msg.suggestedFollowUps.length > 0 &&
                    messages[messages.length - 1]?.id === msg.id &&
                    !sending && (
                      <div className="mt-2 flex flex-wrap gap-1.5 pl-9">
                        {msg.suggestedFollowUps.map(chip => (
                          <button
                            key={chip}
                            type="button"
                            onClick={() => void handleSend(chip)}
                            className="rounded-full border border-slate-200 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-700 transition hover:border-blue-400 hover:text-blue-700 cursor-pointer"
                          >
                            {chip}
                          </button>
                        ))}
                      </div>
                    )}
                </div>
              )
            })}

            {/* AI Thinking Indicator */}
            {sending && (
              <div className="flex items-start gap-2" role="status" aria-live="polite">
                <div className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[#081224] text-sky-400">
                  <Bot size={14} />
                </div>
                <div className="flex items-center gap-2 rounded-2xl rounded-bl-sm border border-slate-200 bg-white px-3.5 py-2.5 text-xs text-slate-600 shadow-xs">
                  <span>Đang phân tích nhu cầu</span>
                  <span className="inline-flex items-center gap-1">
                    <span className="ai-dot h-1.5 w-1.5 rounded-full bg-blue-600" />
                    <span className="ai-dot ai-dot-2 h-1.5 w-1.5 rounded-full bg-blue-600" />
                    <span className="ai-dot ai-dot-3 h-1.5 w-1.5 rounded-full bg-blue-600" />
                  </span>
                </div>
              </div>
            )}

            {/* Error State */}
            {errorMessage && (
              <div className="rounded-xl border border-rose-200 bg-rose-50 px-3 py-2.5 text-xs text-rose-800">
                <div className="flex items-start gap-2">
                  <AlertCircle size={15} className="mt-0.5 shrink-0 text-rose-600" />
                  <div className="flex-1">
                    <p className="font-semibold">{errorMessage}</p>
                    <div className="mt-2 flex flex-wrap gap-2">
                      {lastFailedPrompt && (
                        <button
                          type="button"
                          onClick={() => void handleSend(lastFailedPrompt)}
                          className="rounded-lg bg-rose-600 px-2.5 py-1 text-[11px] font-bold text-white hover:bg-rose-700 cursor-pointer"
                        >
                          Thử gửi lại
                        </button>
                      )}
                      <ZaloConsultButton
                        url={config.zalo.url}
                        phone={config.zalo.phone}
                        label="Hỏi nhân viên qua Zalo"
                        compact
                      />
                    </div>
                  </div>
                </div>
              </div>
            )}

            <div ref={messagesEndRef} />
          </div>

          {/* Collapsible Quick Questions Drawer */}
          {showQuickDrawer && (
            <div className="max-h-36 overflow-y-auto border-t border-slate-200 bg-slate-50 px-3 py-2">
              <div className="mb-1.5 flex items-center justify-between">
                <span className="text-[10px] font-bold tracking-wide text-slate-500 uppercase">Câu hỏi nhanh</span>
                <button
                  type="button"
                  onClick={() => setShowQuickDrawer(false)}
                  className="text-slate-400 hover:text-slate-700 cursor-pointer"
                  aria-label="Ẩn câu hỏi nhanh"
                >
                  <X size={13} />
                </button>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {quickQuestions.map(q => (
                  <button
                    key={q}
                    type="button"
                    disabled={sending}
                    onClick={() => void handleSend(q)}
                    className="rounded-full border border-blue-200 bg-white px-2.5 py-1 text-[11px] font-medium text-blue-800 hover:bg-blue-600 hover:text-white cursor-pointer"
                  >
                    {q}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Footer Utility Strip: Quick Questions Toggle + Zalo Support */}
          <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-200 bg-slate-50/90 px-3 py-1.5">
            <button
              type="button"
              onClick={() => setShowQuickDrawer(prev => !prev)}
              className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2 py-1 text-[11px] font-semibold text-slate-700 transition hover:border-blue-400 hover:text-blue-700 cursor-pointer"
            >
              <Sparkles size={12} className="text-blue-600" />
              <span>Gợi ý nhanh</span>
            </button>
            <ZaloConsultButton
              url={config.zalo.url}
              phone={config.zalo.phone}
              label={config.zalo.buttonLabel}
              compact
            />
          </div>

          {/* Input Bar */}
          <div className="border-t border-slate-200 bg-white p-2.5">
            <div className="flex items-end gap-1.5">
              <div className="relative flex-1">
                <textarea
                  ref={inputRef}
                  rows={1}
                  value={input}
                  maxLength={maxLen}
                  disabled={sending}
                  onChange={e => setInput(e.target.value)}
                  onKeyDown={handleKeyDown}
                  placeholder="Nhập nhu cầu laptop (vd: lập trình 20 triệu)..."
                  aria-label="Nhập tin nhắn tư vấn laptop"
                  className="max-h-24 w-full resize-none rounded-xl border border-slate-300 bg-slate-50 py-2 pr-8 pl-3 text-xs text-slate-900 placeholder:text-slate-400 focus:border-blue-500 focus:bg-white focus:outline-none"
                />
                {input.length > 0 && !sending && (
                  <button
                    type="button"
                    onClick={() => setInput('')}
                    title="Xóa nội dung đang nhập"
                    aria-label="Xóa nội dung"
                    className="absolute top-2 right-2 rounded p-0.5 text-slate-400 hover:bg-slate-200 hover:text-slate-700 cursor-pointer"
                  >
                    <Eraser size={13} />
                  </button>
                )}
              </div>

              <button
                type="button"
                disabled={sending || !input.trim()}
                onClick={() => void handleSend()}
                aria-label="Gửi tin nhắn"
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white shadow-xs transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-45 cursor-pointer"
              >
                <Send size={15} />
              </button>
            </div>
            <div className="mt-1 flex items-center justify-between px-1 text-[10px] text-slate-400">
              <span>Enter để gửi · Shift + Enter xuống dòng</span>
              {input.length > maxLen * 0.75 && (
                <span className="font-code">
                  {input.length}/{maxLen}
                </span>
              )}
            </div>
          </div>
        </section>
      )}

      {/* Floating Chat Button */}
      <button
        type="button"
        onClick={handleToggle}
        aria-label={open ? 'Thu nhỏ trợ lý AI tư vấn laptop' : 'Mở trợ lý AI tư vấn laptop'}
        aria-expanded={open}
        className="ai-chat-fab-enter tactile-btn group relative inline-flex items-center gap-2.5 rounded-full bg-gradient-to-r from-[#081224] via-blue-700 to-blue-600 px-4 py-3 text-white shadow-xl shadow-blue-900/30 hover:from-[#0c1b36] hover:to-blue-500 cursor-pointer"
      >
        <span className="relative flex h-7 w-7 items-center justify-center rounded-full bg-white/15">
          {open ? <X size={17} /> : <Bot size={18} className="text-sky-300" />}
          {!open && (
            <span className="absolute -right-0.5 -bottom-0.5 h-2.5 w-2.5 rounded-full border-2 border-blue-700 bg-emerald-400" />
          )}
        </span>
        <span className="hidden text-xs font-bold tracking-tight sm:inline">
          {open ? 'Thu nhỏ AI' : 'Tư vấn AI'}
        </span>
        {!open && unreadCount > 0 && (
          <span
            aria-label={`${unreadCount} thông báo mới`}
            className="font-code absolute -top-1 -right-1 flex h-5 min-w-5 items-center justify-center rounded-full border-2 border-white bg-rose-600 px-1 text-[10px] font-extrabold text-white shadow-xs"
          >
            {unreadCount}
          </span>
        )}
      </button>
    </div>
  )
}
