import { httpClient } from '../../shared/api/httpClient'
import type {
  AiChatConfig,
  ChatApiResponse,
  CompareApiResponse,
  NewConversationResponse,
} from './types'

const AI_REQUEST_TIMEOUT_MS = 35_000

export const DEFAULT_QUICK_QUESTIONS = [
  'Tôi cần laptop để lập trình.',
  'Tôi cần laptop để chơi game.',
  'Tôi cần laptop để thiết kế đồ họa.',
  'Tôi cần laptop văn phòng.',
  'Tôi cần laptop học tập.',
  'Tôi muốn tìm laptop dưới 15 triệu.',
  'Tôi cần laptop pin lâu, nhẹ và dễ mang theo.',
  'Tôi muốn so sánh hai mẫu laptop.',
]

export async function fetchAiConfig(): Promise<AiChatConfig> {
  const { data } = await httpClient.get<AiChatConfig>('/ai/config')
  return data
}

export async function sendAiChatMessage(payload: {
  sessionId?: string | null
  message: string
}): Promise<ChatApiResponse> {
  const body = payload.sessionId
    ? { sessionId: payload.sessionId, message: payload.message }
    : { message: payload.message }
  const { data } = await httpClient.post<ChatApiResponse>('/ai/chat', body, {
    timeout: AI_REQUEST_TIMEOUT_MS,
  })
  return data
}

export async function compareAiProducts(payload: {
  sessionId?: string | null
  variantIds?: number[]
  productIds?: number[]
  skus?: string[]
  query?: string
  useCase?: string
}): Promise<CompareApiResponse> {
  const { data } = await httpClient.post<CompareApiResponse>('/ai/compare', payload, {
    timeout: AI_REQUEST_TIMEOUT_MS,
  })
  return data
}

export async function startNewAiConversation(previousSessionId?: string | null): Promise<NewConversationResponse> {
  const body = previousSessionId ? { previousSessionId } : {}
  const { data } = await httpClient.post<NewConversationResponse>('/ai/conversations/new', body)
  return data
}

export async function clearAiConversation(sessionId: string): Promise<void> {
  await httpClient.delete(`/ai/conversations/${encodeURIComponent(sessionId)}`)
}
