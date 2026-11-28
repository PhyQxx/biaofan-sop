import request from './index'
import type { ApiResponse } from '@/types'

/**
 * 异常记录视图（与后端 ExceptionView 一致）
 */
export interface ExceptionView {
  id: number
  stepIndex?: number | null
  executionId: number
  sopId?: number | null
  sopTitle?: string | null
  type: string
  description: string
  /** 现场照片地址数组（JSON 字符串，可为空） */
  imageUrls?: string | null
  status: 'pending' | 'resolved'
  resolution?: string | null
  reportedAt?: string | null
  resolvedAt?: string | null
  reporterName?: string | null
  resolvedByName?: string | null
}

/** 我可处理的异常：SOP 由我创建，或所在组织由我担任管理员 */
export const getManageableExceptions = (status?: string) =>
  request.get<unknown, ApiResponse<ExceptionView[]>>('/sop/exceptions/manage', { params: status ? { status } : {} })
    .then((res) => (res.code === 200 && Array.isArray(res.data) ? res.data : []))

/** 处理异常（需填写处理说明） */
export const resolveException = (id: number, resolution: string) =>
  request.put<unknown, ApiResponse<void>>(`/sop/exceptions/${id}/resolve`, { resolution })

/** 解析异常记录里的照片地址数组 */
export const parseExceptionImages = (imageUrls?: string | null): string[] => {
  if (!imageUrls) return []
  try {
    const list = JSON.parse(imageUrls)
    return Array.isArray(list) ? list : []
  } catch {
    return []
  }
}
