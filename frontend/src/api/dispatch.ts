import request from './index'
import type { ApiResponse } from '@/types'

/**
 * 派发记录视图（与后端 DispatchView 一致）
 * 状态以对应的执行单为准
 */
export interface DispatchView {
  id: number
  sopId: number | null
  sopTitle?: string | null
  assigneeId?: number | null
  assigneeName?: string | null
  executionId?: number | null
  executionStatus?: string | null
  deadline?: string | null
  dispatchedAt?: string | null
  dispatcherId?: number | null
  dispatcherName?: string | null
}

export interface BatchDispatchPayload {
  templateIds: number[]
  assigneeIds: number[]
  // ISO 时间，如 2026-12-31T18:00:00；不传表示不限时
  deadline?: string
}

/** 我发起的派发 */
export const getMyDispatches = () =>
  request.get<unknown, ApiResponse<DispatchView[]>>('/sop/dispatches')

/** 派发给我的任务 */
export const getReceivedDispatches = () =>
  request.get<unknown, ApiResponse<DispatchView[]>>('/sop/dispatches/received')

/**
 * 批量派发：只能派发组织内的 SOP，被指派人须为该组织成员
 * 后端业务失败时 HTTP 仍为 200，需要按 code 判断
 */
export const batchDispatch = (data: BatchDispatchPayload) =>
  request.post<unknown, ApiResponse<{ created: number }>>('/sop/batch-dispatch', data)
