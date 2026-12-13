<template>
  <div class="org-manage-page" v-if="org">
    <div class="page-header">
      <div class="header-left">
        <button class="btn-back" aria-label="返回" @click="router.back()">←</button>
        <h2 class="page-title">{{ org.name }} · {{ canManageOrg ? '组织管理' : '组织信息' }}</h2>
      </div>
      <div class="header-right">
        <button
          v-if="!isOwner"
          class="btn-leave"
          @click="handleLeave"
        >退出组织</button>
        <button v-if="canManageOrg" class="btn-primary" @click="handleRefreshInvite">刷新邀请码</button>
      </div>
    </div>

    <div class="manage-grid">
      <!-- Info Section -->
      <div class="card info-card">
        <h3>基本信息</h3>
        <div class="info-row">
          <label>组织名称</label>
          <span>{{ org.name }}</span>
        </div>
        <div class="info-row">
          <label>我的角色</label>
          <span class="role-tag" :class="myRole">{{ roleLabel(myRole) }}</span>
        </div>
        <div class="info-row">
          <label>创建时间</label>
          <span>{{ org.createdAt }}</span>
        </div>
        <div class="info-row invite-row">
          <label>组织邀请码</label>
          <div class="invite-code-wrapper">
            <code class="invite-code">{{ org.inviteCode || '未生成' }}</code>
            <button class="btn-copy" @click="copyInviteCode">复制</button>
          </div>
        </div>
        <p class="invite-hint">将邀请码发送给同事，他们即可加入此组织。</p>

        <!-- 部门（子组织） -->
        <div class="dept-section" v-if="tree.length">
          <h3>部门架构</h3>
          <div class="dept-list">
            <div
              v-for="dept in tree"
              :key="dept.id"
              class="dept-item"
              :style="{ paddingLeft: (deptDepth(dept) - 1) * 20 + 'px' }"
            >
              🏢 {{ dept.name }}
            </div>
          </div>
        </div>
        <button
          v-if="canManageOrg"
          class="btn-text-btn"
          @click="handleAddDepartment"
        >＋ 添加部门</button>
      </div>

      <!-- 加入申请（仅管理员可见有内容时展示） -->
      <div class="card join-requests-card" v-if="canManageOrg && joinRequests.length">
        <div class="section-header">
          <h3>🔑 加入申请（{{ joinRequests.length }}）</h3>
        </div>
        <div class="join-request-list">
          <div v-for="r in joinRequests" :key="r.id" class="join-request-item">
            <div class="member-info">
              <div class="member-avatar">{{ r.username?.charAt(0) }}</div>
              <div class="member-text">
                <div class="member-name">{{ r.username }}</div>
                <div class="member-joined">申请于 {{ r.createdAt?.slice(0, 10) }}</div>
              </div>
            </div>
            <div class="member-actions">
              <button class="btn-xs" @click="handleApproveJoin(r)">通过</button>
              <button class="btn-xs danger" @click="handleRejectJoin(r)">驳回</button>
            </div>
          </div>
        </div>
      </div>

      <!-- Members Section -->
      <div class="card members-card">
        <div class="section-header">
          <h3>成员列表</h3>
          <span class="member-count">{{ members.length }} 人</span>
        </div>
        <div class="member-list">
          <div v-for="m in members" :key="m.userId" class="member-item">
            <div class="member-info">
              <div class="member-avatar">{{ m.username.charAt(0) }}</div>
              <div class="member-text">
                <div class="member-name">
                  {{ m.username }}
                  <span v-if="m.userId === myUserId" class="me-tag">（我）</span>
                </div>
                <div class="member-joined">加入于 {{ m.joinedAt?.slice(0, 10) }}</div>
              </div>
            </div>
            <div class="member-right">
              <div class="member-role-tag" :class="m.role">{{ roleLabel(m.role) }}</div>
              <!-- 操作：所有者可改角色 / 移除 / 转让；管理员只能移除普通成员 -->
              <div class="member-actions" v-if="canOperate(m)">
                <button
                  v-if="isOwner"
                  class="btn-xs"
                  @click="handleToggleRole(m)"
                >{{ m.role === 'admin' ? '设为成员' : '设为管理员' }}</button>
                <button
                  v-if="isOwner && m.role !== 'owner'"
                  class="btn-xs"
                  @click="handleTransfer(m)"
                >转让</button>
                <button
                  v-if="m.role !== 'owner' && canRemove(m)"
                  class="btn-xs danger"
                  @click="handleRemove(m)"
                >移除</button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
  <div v-else class="loading-state">
    加载中...
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import {
  getOrgMembers, refreshInviteCode, setMemberRole, removeMember,
  transferOwnership, leaveOrganization, createSubOrganization,
  getOrganizationTree, getOrgJoinRequests, approveJoinRequest, rejectJoinRequest,
  type OrgMember, type Organization, type JoinRequest,
} from '@/api/org'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const orgId = computed(() => Number(route.query.id || authStore.currentOrgId))
const org = computed(() => authStore.userOrganizations.find(o => o.id === orgId.value))
const members = ref<OrgMember[]>([])
const tree = ref<Organization[]>([])
// 加入组织申请（4.2 审批制）
const joinRequests = ref<JoinRequest[]>([])

const myUserId = computed(() => authStore.userInfo?.id)
const myRole = computed(() =>
  members.value.find(m => m.userId === myUserId.value)?.role || 'member')
const isOwner = computed(() => myRole.value === 'owner')
/** 所有者或管理员可以管理组织（改角色、添加部门） */
const canManageOrg = computed(() => isOwner.value || myRole.value === 'admin')

const roleLabel = (r: string) => ({ owner: '所有者', admin: '管理员', member: '成员' }[r] || r)

/** 当前用户能否对该成员执行操作（自己不能操作自己） */
function canOperate(m: OrgMember): boolean {
  if (m.userId === myUserId.value || m.role === 'owner') return false
  return isOwner.value || myRole.value === 'admin'
}

/** 管理员（非所有者）只能移除普通成员 */
function canRemove(m: OrgMember): boolean {
  return isOwner.value || (myRole.value === 'admin' && m.role === 'member')
}

/** path 形如 ,1,5,10,：非空段数即层级深度（根为 1） */
function deptDepth(dept: Organization): number {
  return (dept.path || '').split(',').filter(s => s).length
}

async function fetchMembers() {
  if (!orgId.value) return
  try {
    const res = await getOrgMembers(orgId.value)
    if (res.code === 200) {
      members.value = res.data
    }
  } catch (e) {
    ElMessage.error('获取成员列表失败')
  }
}

async function fetchJoinRequests() {
  if (!orgId.value) return
  try {
    const res = await getOrgJoinRequests(orgId.value, 'pending')
    if (res.code === 200) joinRequests.value = res.data
  } catch {
    joinRequests.value = []
  }
}

async function handleApproveJoin(r: JoinRequest) {
  try {
    const res = await approveJoinRequest(orgId.value, r.id)
    if (res.code !== 200) {
      ElMessage.error(res.message || '操作失败')
      return
    }
    ElMessage.success(`已通过 ${r.username} 的加入申请`)
    await fetchJoinRequests()
    await fetchMembers()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function handleRejectJoin(r: JoinRequest) {
  let reason: string
  try {
    const result = await ElMessageBox.prompt('驳回时可填写原因，方便申请人了解', `驳回 ${r.username} 的申请`, {
      confirmButtonText: '驳回',
      cancelButtonText: '取消',
      inputPlaceholder: '驳回原因（可选）',
    })
    reason = result.value || ''
  } catch { return }
  try {
    const res = await rejectJoinRequest(orgId.value, r.id, reason)
    if (res.code !== 200) {
      ElMessage.error(res.message || '操作失败')
      return
    }
    ElMessage.success('已驳回申请')
    await fetchJoinRequests()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function fetchTree() {
  if (!orgId.value) return
  try {
    const res = await getOrganizationTree(orgId.value)
    if (res.code === 200) tree.value = res.data
  } catch {
    // 部门为空或无权时不展示
  }
}

async function handleRefreshInvite() {
  if (!orgId.value) return
  try {
    const res = await refreshInviteCode(orgId.value)
    if (res.code === 200) {
      ElMessage.success('邀请码已更新')
      await authStore.fetchMyOrgs()
    } else {
      ElMessage.error(res.message || '刷新失败')
    }
  } catch (e) {
    ElMessage.error('刷新失败，仅所有者可操作')
  }
}

function copyInviteCode() {
  if (org.value?.inviteCode) {
    navigator.clipboard.writeText(org.value.inviteCode)
    ElMessage.success('邀请码已复制到剪贴板')
  }
}

/** 设为管理员 / 设为成员 */
async function handleToggleRole(m: OrgMember) {
  const targetRole = m.role === 'admin' ? 'member' : 'admin'
  try {
    const res = await setMemberRole(orgId.value, m.userId, targetRole)
    if (res.code !== 200) {
      ElMessage.error(res.message || '操作失败')
      return
    }
    ElMessage.success(`已将 ${m.username} 设为${targetRole === 'admin' ? '管理员' : '成员'}`)
    await fetchMembers()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function handleRemove(m: OrgMember) {
  try {
    await ElMessageBox.confirm(
      `确定把 ${m.username} 移出组织吗？`,
      '移除成员',
      { confirmButtonText: '移除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    const res = await removeMember(orgId.value, m.userId)
    if (res.code !== 200) {
      ElMessage.error(res.message || '移除失败')
      return
    }
    ElMessage.success(`已移除 ${m.username}`)
    await fetchMembers()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '移除失败')
  }
}

async function handleTransfer(m: OrgMember) {
  try {
    await ElMessageBox.confirm(
      `确定把组织所有权转让给 ${m.username} 吗？转让后你将变为管理员。`,
      '转让所有权',
      { confirmButtonText: '确认转让', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    const res = await transferOwnership(orgId.value, m.userId)
    if (res.code !== 200) {
      ElMessage.error(res.message || '转让失败')
      return
    }
    ElMessage.success(`已把所有权转让给 ${m.username}`)
    await authStore.fetchMyOrgs()
    await fetchMembers()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '转让失败')
  }
}

async function handleLeave() {
  try {
    await ElMessageBox.confirm(
      '确定退出该组织吗？退出后需要重新使用邀请码加入。',
      '退出组织',
      { confirmButtonText: '确认退出', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  try {
    const res = await leaveOrganization(orgId.value)
    if (res.code !== 200) {
      ElMessage.error(res.message || '退出失败')
      return
    }
    ElMessage.success('已退出组织')
    await authStore.fetchMyOrgs()
    authStore.switchOrg(null)
    router.push('/')
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '退出失败')
  }
}

async function handleAddDepartment() {
  let name: string
  try {
    const result = await ElMessageBox.prompt('部门将作为当前组织的下级，用于按部门查看数据', '添加部门', {
      confirmButtonText: '创建',
      cancelButtonText: '取消',
      inputPlaceholder: '输入部门名称，如：华东销售部',
      inputPattern: /\S+/,
      inputErrorMessage: '部门名称不能为空',
    })
    name = (result.value || '').trim()
  } catch {
    return
  }
  try {
    const res = await createSubOrganization(orgId.value, { name })
    if (res.code !== 200) {
      ElMessage.error(res.message || '创建失败')
      return
    }
    ElMessage.success(`已创建部门「${name}」`)
    await fetchTree()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '创建失败')
  }
}

onMounted(() => {
  if (!org.value) {
    authStore.fetchMyOrgs().then(() => {
      if (!org.value) { router.replace('/org/join'); return }
      fetchMembers()
      fetchTree()
      fetchJoinRequests()
    })
  } else {
    fetchMembers()
    fetchTree()
    fetchJoinRequests()
  }
})
</script>

<style scoped>
.org-manage-page { max-width: 920px; margin: 0 auto; }
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; }
.header-left { display: flex; align-items: center; gap: 12px; }
.btn-back { width: 34px; height: 34px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); background: var(--color-bg-light-elevated); cursor: pointer; }
.page-title { margin: 0; font-size: 22px; font-weight: 700; }
.header-right { display: flex; gap: 10px; }
.btn-primary { height: 34px; padding: 0 16px; background: var(--color-primary); color: #fff; border: none; border-radius: var(--radius-md); font-size: 13px; font-weight: 600; cursor: pointer; }
.btn-leave { height: 34px; padding: 0 16px; background: none; color: var(--color-error); border: 1.5px solid var(--color-error); border-radius: var(--radius-md); font-size: 13px; cursor: pointer; }

.manage-grid { display: flex; flex-direction: column; gap: 16px; }
.card { background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 20px 24px; }
.card h3 { margin: 0 0 12px; font-size: 15px; font-weight: 700; }

.info-row { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; }
.info-row label { width: 90px; flex-shrink: 0; font-size: 13px; color: var(--color-text-secondary); }
.role-tag { padding: 2px 10px; border-radius: 12px; font-size: 12px; font-weight: 600; background: #EEF1F6; }
.role-tag.owner { background: #FFF6E0; color: #D48806; }
.role-tag.admin { background: #E8F3FF; color: #1890FF; }

.invite-row { align-items: center; }
.invite-code-wrapper { display: flex; align-items: center; gap: 8px; }
.invite-code { padding: 4px 12px; background: #F5F6FA; border-radius: var(--radius-sm); font-size: 14px; letter-spacing: 1px; }
.btn-copy { height: 28px; padding: 0 12px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; cursor: pointer; font-size: 12px; }
.invite-hint { margin: 0; font-size: 12px; color: var(--color-text-muted, #999); }

.dept-section { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--color-border-light); }
.dept-list { display: flex; flex-direction: column; gap: 6px; margin-bottom: 10px; }
.dept-item { font-size: 13px; color: var(--color-text-primary); }
.btn-text-btn { background: none; border: none; color: var(--color-primary); font-size: 13px; cursor: pointer; padding: 0; }

.section-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.section-header h3 { margin: 0; }
.member-count { font-size: 13px; color: var(--color-text-muted, #999); }

.member-list { display: flex; flex-direction: column; }
.member-item { display: flex; justify-content: space-between; align-items: center; padding: 10px 0; border-bottom: 1px solid var(--color-border-light); }
.member-item:last-child { border-bottom: none; }
.member-info { display: flex; align-items: center; gap: 12px; }
.member-avatar { width: 36px; height: 36px; border-radius: 50%; background: linear-gradient(135deg, #667eea, #764ba2); color: #fff; display: flex; align-items: center; justify-content: center; font-size: 14px; font-weight: 600; }
.member-name { font-size: 14px; font-weight: 600; }
.me-tag { font-size: 12px; color: var(--color-text-muted, #999); font-weight: 400; }
.member-joined { font-size: 12px; color: var(--color-text-muted, #999); }

.member-right { display: flex; align-items: center; gap: 12px; }
.member-role-tag { padding: 2px 10px; border-radius: 12px; font-size: 12px; font-weight: 600; background: #EEF1F6; }
.member-role-tag.owner { background: #FFF6E0; color: #D48806; }
.member-role-tag.admin { background: #E8F3FF; color: #1890FF; }

.member-actions { display: flex; gap: 6px; }
.btn-xs { height: 26px; padding: 0 10px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 12px; cursor: pointer; }
.btn-xs.danger { color: var(--color-error); border-color: var(--color-error); }

.loading-state { text-align: center; padding: 80px 0; color: var(--color-text-muted, #999); }

/* 加入申请 */
.join-request-list { display: flex; flex-direction: column; }
.join-request-item { display: flex; justify-content: space-between; align-items: center; padding: 10px 0; border-bottom: 1px solid var(--color-border-light); }
.join-request-item:last-child { border-bottom: none; }
</style>
