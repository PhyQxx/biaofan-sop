<template>
  <view class="marine eco-page">
    <view class="tabs">
      <view v-for="tab in tabs" :key="tab.id" class="tab" :class="{active: active === tab.id}" @click="switchTab(tab.id)">{{ tab.name }}</view>
    </view>
    <view v-if="market">
      <input v-if="active === 'market'" v-model="keyword" class="find-flow" placeholder="输入模板名称后搜索" confirm-type="search" @confirm="load(1)" />
    </view>
    <picker v-else :range="spaces" range-key="name" :value="spaceIndex" @change="chooseSpace">
      <view class="space-name">{{ spaces[spaceIndex].name }}　⌄</view>
    </picker>
    <view v-if="active === 'leaderboard'" class="subnav">
      <button v-for="p in periods" :key="p.id" :class="{ chosen: period === p.id }" @click="period = p.id; load(1)">{{ p.name }}</button>
    </view>
    <view v-if="active === 'profile'" class="subnav">
      <button v-for="p in panels" :key="p.id" :class="{ chosen: panel === p.id }" @click="panel = p.id; load(1)">{{ p.name }}</button>
    </view>
    <view v-if="loading" class="sheet">加载中…</view>
    <view v-else-if="failed" class="sheet" @click="load(page)">加载失败，点击重试</view>
    <template v-else>
      <view v-if="active === 'profile' && profile" class="sheet">
        <view class="line"><text class="heading">Lv. {{ profile.level }} · {{ profile.rankName }}</text><text>{{ balance }} 可用积分</text></view>
        <progress :percent="profile.expProgress" activeColor="#0875f8" border-radius="6" />
        <view class="line"><text>累计 {{ profile.totalScore }} 分</text><text>连续执行 {{ profile.streakDays }} 天</text></view>
        <template v-if="panel === 'growth' && season">
          <view class="line"><text>{{ season.completed ? '今日已签到' : '首次完成自动签到' }}</text><text>{{ season.completed >= 3 ? '今日挑战已完成' : '每日挑战 ' + season.completed + ' / 3' }}</text></view>
          <view class="line"><text>{{ season.month }} · {{ season.title }}</text><text>本月 {{ season.earned }} 分</text></view>
          <text class="hint">每月获得 1、100、300 分可依次解锁启航者、远航者、领航者。兑换不影响赛季成绩。</text>
        </template>
      </view>
      <view v-if="market">
        <view v-for="item in rows" :key="item.templateId" class="sheet">
          <text class="heading" @click="preview(item)">{{ item.title }}　›</text>
          <text class="hint">{{ item.authorName }} · {{ item.stepCount }} 步 · 使用 {{ item.useCount || 0 }} 次</text>
          <view class="line">
            <button :disabled="busy" @click="favorite(item)">{{ active === 'favorites' ? '取消收藏' : '收藏' }}</button>
            <button class="chosen" :disabled="busy" @click="copy(item)">复制为草稿</button>
          </view>
        </view>
      </view>
      <view v-else-if="rows.length" class="sheet">
        <text class="heading">{{ listName }}</text>
        <view v-for="(item,i) in rows" :key="i" class="line">
          <template v-if="active === 'leaderboard'"><text>{{ i + 1 }}　{{ item.username || item.orgName }}</text><text>{{ item.score }} 分</text></template>
          <template v-else-if="panel === 'store'">
            <text>{{ item.name }} · {{ item.price }} 分</text>
            <button :disabled="busy || item.price > balance || item.stock === 0" @click="redeem(item)">兑换</button>
          </template>
          <template v-else-if="panel === 'history'"><text>{{ item.reason }}</text><text>{{ item.amount > 0 ? '+' : '' }}{{ item.amount }}</text></template>
          <template v-else><text @click="badgeInfo(item)">{{ item.name }}　›</text><text>{{ item.unlocked ? '已获得' : '未解锁' }}</text></template>
        </view>
      </view>
      <view v-if="!rows.length" class="sheet">暂无{{ listName }}记录</view>
      <view v-if="page > 1 || more" class="line pager">
        <button :disabled="page === 1" @click="load(page - 1)">上一页</button>
        <text>第 {{ page }} 页</text>
        <button :disabled="!more" @click="load(page + 1)">下一页</button>
      </view>
    </template>
  </view>
</template>

<script>
import api from '../../api'
const service = api.ecosystem
const size = 20
export default {
  data() {
    return {
      tabs: [{id:'profile',name:'成长'}, {id:'leaderboard',name:'排行榜'}, {id:'market',name:'模板市场'}, {id:'favorites',name:'收藏'}],
      panels: [{id:'growth',name:'徽章墙'}, {id:'history',name:'积分明细'}, {id:'store',name:'积分商城'}],
      periods: [{id:'week',name:'周榜'}, {id:'month',name:'月榜'}, {id:'all',name:'总榜'}, {id:'teams',name:'团队竞赛'}],
      active:'profile', period:'month', panel:'growth', spaceIndex:0, spaces:[{id:null,name:'个人空间'}],
      rows:[], profile:null, season:null, balance:0, loading:false, failed:false, busy:false,
      page:1, more:false, keyword:'', requestId:0
    }
  },
  computed: {
    market() { return this.active === 'market' || this.active === 'favorites' },
    listName() {
      if (this.market) return this.active === 'favorites' ? '收藏' : '模板'
      if (this.active === 'leaderboard') return this.period === 'teams' ? '团队竞赛' : '积分排行'
      return this.panels.find(t => t.id === this.panel).name
    }
  },
  onLoad(options) {
    service.organizations().then(res => {
      if (Array.isArray(res.data)) this.spaces.push(...res.data)
    }).catch(() => {})
    this.switchTab(this.tabs.some(t => t.id === options.tab) ? options.tab : 'profile')
  },
  methods: {
    switchTab(tab) { this.active = tab; this.load(1) },
    chooseSpace(event) { this.spaceIndex = Number(event.detail.value); this.load(1) },
    async load(page) {
      const id = ++this.requestId
      const orgId = this.spaces[this.spaceIndex].id
      const params = orgId ? { orgId } : {}
      this.page = page
      this.loading = true
      this.failed = false
      this.more = false
      this.rows = []
      try {
        if (this.market) {
          const {data} = await service.market(this.active === 'favorites', { keyword:this.keyword.trim(), page, pageSize:size })
          if (id !== this.requestId) return
          this.rows = data.templates || []
          this.more = page * size < data.total
        } else if (this.active === 'leaderboard') {
          const team = this.period === 'teams'
          if (team && !orgId) {
            uni.showToast({title:'请先选择组织空间',icon:'none'})
            return
          }
          const {data} = await service.growth(team ? 'season' : 'leaderboard', { ...params, period:this.period })
          if (id !== this.requestId) return
          this.rows = team ? data.teams : data
        } else {
          const [stats, wallet, extra] = await Promise.all([
            service.growth('profile',params), service.growth('score',params),
            this.panel === 'growth' ? service.growth('season', params).catch(() => null)
              : service.growth(this.panel === 'history' ? 'score/history' : 'store', { ...params, page, size })
          ])
          if (id !== this.requestId) return
          this.profile = stats.data
          this.balance = wallet.data.balance
          if (this.panel === 'growth') {
            this.season = extra?.data
            this.rows = stats.data.badges || []
          } else if (this.panel === 'store') {
            this.rows = extra.data.records
            this.more = page * size < extra.data.total
          } else {
            this.rows = extra.data
            this.more = this.rows.length === size
          }
        }
      } catch {
        if (id === this.requestId) this.failed = true
      } finally {
        if (id === this.requestId) this.loading = false
      }
    },
    badgeInfo(item) { uni.showModal({title:item.name, content:item.description || '完成对应挑战即可解锁', showCancel:false}) },
    async preview(item) {
      try {
        const {data} = await service.template(item.templateId)
        const steps = (data.steps || []).map((s,i) => (i+1) + '. ' + s.title)
        uni.showModal({title:item.title, content:steps.join('\n') || data.description || '暂无步骤', showCancel:false})
      } catch { /* request shows errors */ }
    },
    async perform(action, message) {
      if (this.busy) return
      this.busy = true
      try {
        await action()
        await this.load(this.page)
        uni.showToast({title:message, icon:'none'})
      } catch { /* request shows errors */ }
      finally { this.busy = false }
    },
    favorite(item) {
      const remove = this.active === 'favorites'
      this.perform(() => service.template(item.templateId, '/favorite', remove ? 'DELETE' : 'POST'), remove ? '已取消收藏' : '已收藏')
    },
    copy(item) {
      uni.showModal({title:'复制为个人 SOP 草稿',content:item.title,success:r=>{
        if (r.confirm) this.perform(() => service.template(item.templateId,'/use','POST',{sopName:item.title}), '已复制，可在电脑端编辑')
      }})
    },
    redeem(item) {
      const org = this.spaces[this.spaceIndex]
      uni.showModal({title:'兑换确认',content:org.name + ' · 使用 ' + item.price + ' 积分兑换' + item.name,success:r=>{
        if (r.confirm) this.perform(() => service.redeem(item.id,org.id), '兑换成功')
      }})
    }
  }
}
</script>

<style scoped>
.eco-page {padding:12rpx 0 100rpx;font-size:28rpx}
.tabs,.line,.subnav {display:flex;align-items:center;justify-content:space-between;gap:10rpx}
.tab {flex:1;text-align:center}
.sheet,.space-name,.subnav,.pager {margin:22rpx 28rpx}
.sheet {padding:26rpx}
.space-name,.heading {font-weight:650;font-size:31rpx}
.line {padding:21rpx 0;border-bottom:1px solid #e4ebf5}
.line:last-child {border:0;padding-bottom:0}
.hint {display:block;color:#61728b;margin-top:18rpx;font-size:25rpx;line-height:1.6}
button {font-size:26rpx;padding:0 24rpx;margin:0;color:#005dc7;background:#e7f1ff;line-height:78rpx;border-radius:50rpx}
.chosen {color:white;background:#006add}
</style>
