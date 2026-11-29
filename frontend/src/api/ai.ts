/**
 * AI 模块接口
 * 策略模式多模型支持：DeepSeek / GLM(智谱) / MiniMax
 */
import type { ApiResponse } from '@/types'
import request from './index'

/** AI 接口超时：模型响应较慢（后端读超时 60 秒），不沿用实例默认的 10 秒 */
const AI_TIMEOUT = 90000

// ========== AI 配置 ==========

export interface AiModelConfig {
  id?: number
  userId?: number
  modelType: string          // 'deepseek' | 'glm' | 'minimax'
  apiUrl?: string
  apiKey?: string
  modelName?: string
  systemPrompt?: string
  enabled?: boolean
  temperature?: number
}

export const getAiConfig = () => request.get<any, ApiResponse<AiModelConfig>>('/ai/config')

export const saveAiConfig = (config: AiModelConfig) =>
  request.post<any, ApiResponse<any>>('/ai/config', config)

export const deleteAiConfig = () => request.delete<any, ApiResponse<any>>('/ai/config')

// ========== SOP AI 三大功能 ==========

/** AI 辅助创建 SOP */
export interface AiGenerateSopRequest {
  goal: string               // 用户描述的目标
  title?: string
  category?: string
  tags?: string
  modelType?: string
}
export const generateSopByAi = (data: AiGenerateSopRequest) =>
  request.post<any, ApiResponse<string>>('/ai/sop/generate', data, { timeout: AI_TIMEOUT })

/** AI 执行指导 */
export interface AiExecuteGuidanceRequest {
  stepTitle: string
  stepDescription?: string
  stepIndex: number
  totalSteps: number
  checkData?: Record<string, unknown>
  notes?: string
  modelType?: string
}
export const getExecuteGuidance = (data: AiExecuteGuidanceRequest) =>
  request.post<any, ApiResponse<string>>('/ai/sop/execute/guidance', data, { timeout: AI_TIMEOUT })

/** AI 发布审核 */
export interface AiReviewRequest {
  sopId: number
}
export interface AiReviewResponse {
  id: number
  sopId: number
  sopVersion: number
  reviewMode: string
  verdict: 'pass' | 'warning' | 'reject'
  issues: string   // JSON 数组
  suggestions: string  // JSON 数组
  score?: number
  rawResponse: string
  modelType: string
  costMs: number
  createdAt: string
}
export const reviewSopByAi = (data: AiReviewRequest) =>
  request.post<any, ApiResponse<AiReviewResponse>>('/ai/sop/review', data, { timeout: AI_TIMEOUT })

/** AI 步骤智能补全 */
export interface AiPredictNextRequest {
  title: string
  existingStepsJson: string
}
export const predictNextSteps = (data: AiPredictNextRequest) =>
  request.post<any, ApiResponse<string>>('/ai/sop/predict-next', data, { timeout: AI_TIMEOUT })

/** 组织级智能 Q&A */
export interface AiOrgQaRequest {
  orgId: number
  question: string
}
export const getOrgQa = (data: AiOrgQaRequest) =>
  request.post<any, ApiResponse<string>>('/ai/org/qa', data, { timeout: AI_TIMEOUT })

// ========== 流式对话（4.5） ==========

/**
 * 解析 fetch 读出的 SSE 文本流，按事件回调
 * 后端事件：delta（增量）/ done（完整内容）/ error
 */
async function consumeSse(
  response: Response,
  handlers: { onDelta?: (delta: string) => void; onDone?: (full: string) => void },
): Promise<string> {
  if (!response.body) throw new Error('浏览器不支持流式读取')
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let full = ''
  let event = 'message'
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    const parts = buffer.split('\n\n')
    buffer = parts.pop() ?? ''
    for (const part of parts) {
      let data = ''
      event = 'message'
      for (const line of part.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        else if (line.startsWith('data:')) data += line.slice(5).trim()
      }
      if (!data) continue
      const payload = JSON.parse(data)
      if (event === 'delta' && payload.content) {
        full += payload.content
        handlers.onDelta?.(payload.content)
      } else if (event === 'done' && payload.content) {
        full = payload.content
        handlers.onDone?.(full)
      } else if (event === 'error') {
        throw new Error(payload.message || 'AI 服务繁忙')
      }
    }
  }
  return full
}

/** 组织问答流式版：逐段返回内容，最终 resolve 完整回答 */
export const streamOrgQa = (
  data: { orgId: number; question: string },
  onDelta?: (delta: string) => void,
): Promise<string> =>
  fetch('/api/ai/org/qa/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${localStorage.getItem('bf_token') ?? ''}`,
    },
    body: JSON.stringify(data),
  }).then(async (res) => {
    if (!res.ok) {
      // 业务错误（限流 / 非成员等）以 JSON 返回
      const err = await res.json().catch(() => ({ message: '请求失败' }))
      throw new Error(err.message || '请求失败')
    }
    return consumeSse(res, { onDelta })
  })

/** 通用对话流式版 */
export const aiChatStream = (
  data: AiChatRequest,
  onDelta?: (delta: string) => void,
): Promise<string> =>
  fetch('/api/ai/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${localStorage.getItem('bf_token') ?? ''}`,
    },
    body: JSON.stringify(data),
  }).then(async (res) => {
    if (!res.ok) {
      const err = await res.json().catch(() => ({ message: '请求失败' }))
      throw new Error(err.message || '请求失败')
    }
    return consumeSse(res, { onDelta })
  })

/** 执行指导流式版（4.5）：逐段回调，最终 resolve 完整指导文本 */
export const streamExecuteGuidance = (
  data: AiExecuteGuidanceRequest,
  onDelta?: (delta: string) => void,
): Promise<string> =>
  fetch('/api/ai/sop/execute/guidance/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${localStorage.getItem('bf_token') ?? ''}`,
    },
    body: JSON.stringify(data),
  }).then(async (res) => {
    if (!res.ok) {
      const err = await res.json().catch(() => ({ message: '请求失败' }))
      throw new Error(err.message || '请求失败')
    }
    return consumeSse(res, { onDelta })
  })

// ========== 通用对话 ==========

export interface AiChatRequest {
  // 模型与接口地址只取已保存的配置，后端不接受请求级覆盖
  systemPrompt?: string
  content: string
  temperature?: number
}
export const aiChat = (data: AiChatRequest) =>
  request.post<any, ApiResponse<string>>('/ai/chat', data, { timeout: AI_TIMEOUT })
