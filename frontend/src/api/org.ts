import request from './index'
import type { ApiResponse } from '@/types'

export interface Organization {
  id: number
  name: string
  ownerId: number
  inviteCode?: string
  description?: string
  logoUrl?: string
  /** 组织路径，形如 ,1,5,10,（含自身与全部祖先），用于构建部门树 */
  path?: string
  parentId?: number | null
  /** company 公司 / department 部门 */
  type?: string
  createdAt?: string
  updatedAt?: string
}

export interface OrgMember {
  userId: number
  username: string
  role: 'owner' | 'admin' | 'member'
  joinedAt: string
}

/**
 * 获取我的组织列表
 */
export const getMyOrganizations = () =>
  request.get<unknown, ApiResponse<Organization[]>>('/organizations/my')

/**
 * 创建组织
 */
export const createOrganization = (data: { name: string; description?: string; logoUrl?: string }) =>
  request.post<any, ApiResponse<Organization>>('/organizations', data)

/**
 * 加入组织
 */
export const joinOrganization = (inviteCode: string) =>
  request.post<any, ApiResponse<void>>('/organizations/join', { inviteCode })

/**
 * 获取组织成员
 */
export const getOrgMembers = (orgId: number) =>
  request.get<unknown, ApiResponse<OrgMember[]>>(`/organizations/${orgId}/members`)

/**
 * 刷新邀请码
 */
export const refreshInviteCode = (orgId: number) =>
  request.post<unknown, ApiResponse<{ inviteCode: string }>>(`/organizations/${orgId}/invite-code/refresh`)

// ============ 组织管理（角色 / 移除 / 退出 / 转让 / 部门） ============

/** 设置成员角色（仅所有者）：role 为 admin / member */
export const setMemberRole = (orgId: number, memberId: number, role: 'admin' | 'member') =>
  request.put<unknown, ApiResponse<void>>(`/organizations/${orgId}/members/${memberId}/role`, { role })

/** 移除成员（所有者或管理员；管理员只能移除普通成员） */
export const removeMember = (orgId: number, memberId: number) =>
  request.delete<unknown, ApiResponse<void>>(`/organizations/${orgId}/members/${memberId}`)

/** 退出组织（所有者需先转让所有权） */
export const leaveOrganization = (orgId: number) =>
  request.post<unknown, ApiResponse<void>>(`/organizations/${orgId}/leave`)

/** 转让所有权（仅所有者）：新所有者须为组织成员 */
export const transferOwnership = (orgId: number, newOwnerId: number) =>
  request.post<unknown, ApiResponse<void>>(`/organizations/${orgId}/transfer`, { newOwnerId })

/** 创建子组织（部门，仅组织管理员） */
export const createSubOrganization = (orgId: number, data: { name: string; description?: string }) =>
  request.post<unknown, ApiResponse<Organization>>(`/organizations/${orgId}/sub`, data)

/** 组织架构树（含下级部门，按 path 排序） */
export const getOrganizationTree = (orgId: number) =>
  request.get<unknown, ApiResponse<Organization[]>>(`/organizations/${orgId}/tree`)

// ============ 加入组织审批（4.2） ============

/** 加入申请记录 */
export interface JoinRequest {
  id: number
  userId?: number
  username?: string
  orgId?: number
  orgName?: string
  status: 'pending' | 'approved' | 'rejected'
  reason?: string | null
  createdAt?: string
  reviewedAt?: string | null
}

/** 我的加入申请（申请人查看审批进度） */
export const getMyJoinRequests = () =>
  request.get<unknown, ApiResponse<JoinRequest[]>>('/organizations/my-join-requests')

/** 组织的加入申请列表（仅组织管理员） */
export const getOrgJoinRequests = (orgId: number, status?: string) =>
  request.get<unknown, ApiResponse<JoinRequest[]>>(`/organizations/${orgId}/join-requests`, {
    params: status ? { status } : {},
  })

/** 通过加入申请（仅组织管理员） */
export const approveJoinRequest = (orgId: number, requestId: number, reason?: string) =>
  request.post<unknown, ApiResponse<void>>(`/organizations/${orgId}/join-requests/${requestId}/approve`, { reason })

/** 驳回加入申请（仅组织管理员，可填原因） */
export const rejectJoinRequest = (orgId: number, requestId: number, reason?: string) =>
  request.post<unknown, ApiResponse<void>>(`/organizations/${orgId}/join-requests/${requestId}/reject`, { reason })
