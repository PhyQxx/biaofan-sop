import request from '@/api'
import type { ApiResponse } from '@/types'

// ============ 类型定义（与后端 GamificationController 的返回结构一致） ============

/**
 * 徽章
 */
export interface Badge {
  id: number
  badgeKey: string
  name: string
  icon: string
  rarity: 'bronze' | 'silver' | 'gold'
  description: string
  unlocked: boolean
  // 以下字段用户徽章接口不返回，保留为可选以兼容展示组件
  condition?: string
  rewardExp?: number
  rewardScore?: number
  progress?: number
  target?: number
}

/**
 * 积分流水
 */
export interface ScoreHistory {
  id: number
  type: string             // earn / redeem
  description: string      // 变动原因
  change: number           // 变动数量，正数增加、负数扣减
  createdAt: string
}

/**
 * 成长档案
 */
export interface GamificationProfile {
  userId: number
  level: number             // 当前等级
  exp: number               // 当前等级内的经验
  expToNext: number         // 升级所需经验
  expProgress: number       // 升级进度百分比
  rank: string              // 段位 key
  rankName: string          // 段位名称
  rankIcon: string
  totalScore: number        // 累计积分
  streakDays: number
  lastActiveAt?: string
  badges: Badge[]
  totalBadges: number
  unlockedBadges: number
  recentHistory: ScoreHistory[]
}

/**
 * 积分账户
 */
export interface ScoreAccount {
  balance: number           // 可用积分
  totalEarned: number
  totalSpent: number
}

/**
 * 排行榜项
 */
export interface LeaderboardItem {
  rank: number
  userId: number
  username: string
  score: number             // 总积分
  level: number
  rankTitle: string         // 段位名称
  isMe?: boolean
}

/**
 * 商城商品
 */
export interface StoreProduct {
  id: number
  name: string
  icon: string
  description: string
  price: number
  stock: number | null   // 为空表示不限量
  active: boolean
}

export interface StorePage {
  records: StoreProduct[]
  total: number
}

/**
 * 兑换结果
 */
export interface RedeemResult {
  success: boolean
  message: string
  productName?: string
  remainingScore?: number
}

// ============ 工具 ============

/** 后端流水字段：amount / reason，映射为前端的 change / description */
function mapHistory(raw: any): ScoreHistory {
  return {
    id: raw.id,
    type: raw.type,
    description: raw.reason ?? '',
    change: Number(raw.amount ?? 0),
    createdAt: raw.createdAt,
  }
}

// ============ API 接口 ============
export const gamificationApi = {
  // 获取成长档案，orgId 为空取个人档案，否则取该组织下的档案
  getProfile: (orgId?: number | null) =>
    request.get<any, ApiResponse<GamificationProfile>>('/gamification/profile', { params: { orgId } })
      .then((res): GamificationProfile | null => {
        if (res.code !== 200 || !res.data) return null
        return { ...res.data, recentHistory: (res.data.recentHistory ?? []).map(mapHistory) }
      }),

  // 获取徽章列表
  getBadges: () =>
    request.get<any, ApiResponse<Badge[]>>('/gamification/badges')
      .then((res) => (res.code === 200 && Array.isArray(res.data) ? res.data : [])),

  // 获取积分排行榜：orgId 为空是个人空间总榜，否则为该组织榜单
  // 周榜 / 月榜统计周期内新获得的积分，总榜为累计积分
  getLeaderboard: (period: 'day' | 'week' | 'month' | 'all', orgId?: number | null) =>
    request.get<any, ApiResponse<LeaderboardItem[]>>('/gamification/leaderboard', { params: { period, orgId } })
      .then((res) => (res.code === 200 && Array.isArray(res.data) ? res.data : [])),

  // 获取积分账户（可用积分用于兑换）
  getScore: (orgId?: number | null) =>
    request.get<any, ApiResponse<ScoreAccount>>('/gamification/score', { params: { orgId } }),

  // 获取积分流水，后端返回数组、不返回总数
  getScoreHistory: (orgId?: number | null, page = 1, size = 20) =>
    request.get<any, ApiResponse<unknown[]>>('/gamification/score/history', { params: { orgId, page, size } })
      .then(res => {
        if (res.code !== 200 || !Array.isArray(res.data)) throw new Error(res.message)
        return res.data.map(mapHistory)
      }),

  // 兑换商品。后端业务失败（积分不足等）时 HTTP 仍为 200，这里统一转成 success 标记
  redeem: (productId: number, orgId?: number | null) =>
    request.post<any, ApiResponse<{ productId: number; productName: string; remainingScore: number }>>(
      '/gamification/score/redeem', { productId }, { params: { orgId } })
      .then((res): RedeemResult => {
        if (res.code !== 200 || !res.data) {
          return { success: false, message: res.message || '兑换失败' }
        }
        return {
          success: true,
          message: `兑换成功：${res.data.productName}`,
          productName: res.data.productName,
          remainingScore: Number(res.data.remainingScore ?? 0),
        }
      }),

  // 获取商城商品列表
  getStore: (page = 1, size = 20) =>
    request.get<any, ApiResponse<StorePage>>('/gamification/store', { params: { page, size } })
      .then(res => {
        if (res.code !== 200 || !Array.isArray(res.data?.records)) throw new Error(res.message)
        return res.data
      }),

  // 获取成长进度
  getProgress: (orgId?: number | null) =>
    request.get<any, ApiResponse<GamificationProfile>>('/gamification/progress', { params: { orgId } }),
}
