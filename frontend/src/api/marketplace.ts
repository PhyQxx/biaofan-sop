import request from './index'
import type { ApiResponse } from '@/types'

// ============ 类型定义 ============

/**
 * 模板实体
 * SOP模板，包含模板基本信息
 */
export interface Template {
  id?: number
  templateId?: string         // 模板ID
  sopId?: string               // 关联SOP ID
  title: string               // 模板标题
  description?: string        // 模板描述
  category: string            // 类别
  subCategory?: string         // 子类别
  coverUrl?: string           // 封面URL
  authorId: string            // 作者ID
  authorName?: string         // 作者名称
  stepCount?: number          // 步骤数量
  estimatedDuration?: string  // 预计时长
  avgRating?: number          // 平均评分
  ratingCount?: number        // 评分次数
  useCount?: number           // 使用次数
  status: string              // 状态：pending/approved/rejected
  rejectReason?: string       // 驳回原因
  auditedBy?: string           // 审核人
  auditedAt?: string           // 审核时间
  createdAt?: string          // 创建时间
  updatedAt?: string           // 更新时间
  // 额外字段（详情页）
  steps?: TemplateStep[]      // 模板步骤列表
  isFavorited?: boolean       // 是否已收藏
  hasReviewed?: boolean       // 是否已评价
}

/**
 * 模板步骤
 * 模板的单个步骤信息
 */
export interface TemplateStep {
  stepOrder: number          // 步骤序号
  title: string             // 步骤标题
  description?: string       // 步骤描述
  estimatedDuration?: string // 预计时长
}

/**
 * 评价实体
 * 用户对模板的评价
 */
export interface Review {
  id?: number
  templateId: string        // 模板ID
  userId: string             // 用户ID
  userName?: string          // 用户名
  rating: number             // 评分（1-5）
  comment?: string           // 评论内容
  createdAt?: string         // 评论时间
}

/**
 * 模板列表数据
 * 包含分页信息的模板列表
 */
export interface TemplateListData {
  total: number              // 总数
  templates: Template[]      // 模板列表
  page: number               // 当前页
  page_size: number          // 每页数量
}

/**
 * 评价列表数据
 * 包含分页信息的评价列表
 */
export interface ReviewListData {
  total: number              // 总数
  reviews: Review[]           // 评价列表
  page: number               // 当前页
  page_size: number           // 每页数量
}

// ============ 商城 API（用户端） ============

/**
 * 获取模板列表（支持分类/搜索/排序/分页）
 * @param params 查询参数：category分类、keyword关键词、sort排序、page页码、pageSize每页数量
 */
export const getTemplates = (params: {
  category?: string
  keyword?: string
  sort?: string
  page?: number
  pageSize?: number
}) =>
  request.get<unknown, ApiResponse<TemplateListData>>('/marketplace/templates', {
    params: {
      ...params,
      pageSize: params.pageSize || 20
    }
  })

/**
 * 获取模板详情（含步骤、收藏状态）
 * @param templateId 模板ID
 */
/** 模板详情：模板信息 + 步骤预览 + 当前用户的收藏 / 评价状态 */
export interface TemplateDetail extends Template {
  steps: TemplateStep[]
  isFavorited: boolean
  hasReviewed: boolean
}

/**
 * 详情接口后端按下划线命名返回字段，这里统一转成列表接口使用的驼峰结构
 */
const mapTemplateDetail = (d: any): TemplateDetail => ({
  id: d.id,
  templateId: d.template_id,
  sopId: d.sop_id,
  title: d.title,
  description: d.description,
  category: d.category,
  subCategory: d.sub_category,
  coverUrl: d.cover_url,
  authorId: d.author_id,
  authorName: d.author_name,
  stepCount: d.step_count,
  estimatedDuration: d.estimated_duration,
  avgRating: d.avg_rating,
  ratingCount: d.rating_count,
  useCount: d.use_count,
  status: d.status,
  createdAt: d.created_at,
  steps: Array.isArray(d.steps) ? d.steps : [],
  isFavorited: !!d.is_favorited,
  hasReviewed: !!d.has_reviewed,
})

export const getTemplateDetail = (templateId: string) =>
  request.get<any, ApiResponse<any>>(`/marketplace/templates/${templateId}`)
    .then((res): ApiResponse<TemplateDetail | null> => ({
      code: res.code,
      message: res.message,
      success: res.success,
      data: res.code === 200 && res.data ? mapTemplateDetail(res.data) : null,
    }))

/**
 * 使用模板（复制为用户 SOP）
 * @param templateId 模板ID
 * @param data sopName新的SOP名称
 */
export const useTemplate = (templateId: string, data: { sopName?: string }) =>
  request.post<unknown, ApiResponse<unknown>>(`/marketplace/templates/${templateId}/use`, data)

/**
 * 收藏模板
 * @param templateId 模板ID
 */
export const favoriteTemplate = (templateId: string) =>
  request.post<unknown, ApiResponse<unknown>>(`/marketplace/templates/${templateId}/favorite`)

/**
 * 取消收藏
 * @param templateId 模板ID
 */
export const unfavoriteTemplate = (templateId: string) =>
  request.delete<unknown, ApiResponse<unknown>>(`/marketplace/templates/${templateId}/favorite`)

/**
 * 获取我的收藏列表
 * @param params page页码、pageSize每页数量
 */
export const getFavorites = (params: { page?: number; pageSize?: number }) =>
  request.get<unknown, ApiResponse<TemplateListData>>('/marketplace/templates/favorites', {
    params: {
      page: params.page || 1,
      pageSize: params.pageSize || 20
    }
  })

/**
 * 提交模板审核
 * @param data sopId关联SOP ID、title标题、description描述、category类别、subCategory子类别
 */
export const submitTemplate = (data: {
  sopId: string
  title: string
  description?: string
  category: string
  subCategory?: string
  coverUrl?: string
}) =>
  request.post<unknown, ApiResponse<unknown>>('/marketplace/templates', data)

/**
 * 获取评价列表
 * @param templateId 模板ID
 * @param params page页码、pageSize每页数量
 */
export const getReviews = (templateId: string, params?: { page?: number; pageSize?: number }) =>
  request.get<unknown, ApiResponse<ReviewListData>>(`/marketplace/templates/${templateId}/reviews`, {
    params: {
      page: params?.page || 1,
      pageSize: params?.pageSize || 10
    }
  })

/**
 * 提交评价
 * @param templateId 模板ID
 * @param data rating评分、comment评论内容
 */
export const submitReview = (templateId: string, data: { rating: number; comment?: string }) =>
  request.post<unknown, ApiResponse<unknown>>(`/marketplace/templates/${templateId}/reviews`, data)

// ============ 管理端 API ============

/**
 * 获取审核列表
 * @param params status审核状态、page页码、pageSize每页数量
 */
export const getAuditList = (params?: { status?: string; page?: number; pageSize?: number }) =>
  request.get<unknown, ApiResponse<TemplateListData>>('/admin/marketplace/templates', {
    params: {
      ...params,
      pageSize: params?.pageSize || 20
    }
  })

/**
 * 审核操作（通过/驳回）
 * @param templateId 模板ID
 * @param data status状态、rejectReason驳回原因
 */
export const auditTemplate = (templateId: string, data: { status: string; rejectReason?: string }) =>
  request.put<unknown, ApiResponse<unknown>>(`/admin/marketplace/templates/${templateId}/audit`, data)

/**
 * 下架模板
 * @param templateId 模板ID
 */
export const offlineTemplate = (templateId: string) =>
  request.delete<unknown, ApiResponse<unknown>>(`/admin/marketplace/templates/${templateId}`)
