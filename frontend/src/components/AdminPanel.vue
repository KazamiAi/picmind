<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { request } from '../api'
import { getAiProviderLabel } from '../ai'
import { statusLabels, type ImageInfo, type Page, type ReviewFeedback } from '../types'
import SharedReviewFeedbackPanel from './SharedReviewFeedbackPanel.vue'

interface AdminImage extends ImageInfo {
  version: number
  aiStatus: number | null
  aiFailureReason: string
  aiReviewFeedback: ReviewFeedback | null
  manualReviewDecision: string
  manualReviewTime: string | null
}
const props = defineProps<{ revision: number }>()
const emit = defineEmits<{ changed: [] }>()
const images = ref<AdminImage[]>([])
const total = ref(0), page = ref(1)
const status = ref('review'), rating = ref('all')
const searchInput = ref(''), query = ref('')
const loading = ref(false), failed = ref(false), submitting = ref(false)
const selected = ref<AdminImage | null>(null)
const reason = ref('')
const approvalRating = ref<'GENERAL' | 'RESTRICTED'>('GENERAL')
let generation = 0
let disposed = false
let controller: AbortController | undefined
let refreshTimer: ReturnType<typeof setTimeout> | undefined

function originalUrl(id: number) { return `/api/admin/images/${id}/file` }
function label(value: number | null) { return value === null ? '尚无 AI 结论' : statusLabels[value as ImageInfo['status']] || '未知状态' }
function pick(image: AdminImage) {
  selected.value = image
  reason.value = ''
  approvalRating.value = image.restrictedSubmission || image.contentRating === 'RESTRICTED' ? 'RESTRICTED' : 'GENERAL'
}
async function load() {
  const run = ++generation
  controller?.abort()
  const abort = new AbortController()
  controller = abort
  loading.value = true
  failed.value = false
  try {
    const result = await request<Page<AdminImage>>({ url: '/admin/images', params: { status: status.value, rating: rating.value, query: query.value, page: page.value, size: 20 }, signal: abort.signal, quiet: true })
    if (run !== generation || disposed || abort.signal.aborted) return
    images.value = result.records
    total.value = result.total
    if (page.value > 1 && !result.records.length) { page.value = Math.max(1, Math.ceil(result.total / 20)); return }
  } catch { if (run === generation && !disposed && !abort.signal.aborted) failed.value = true }
  finally { if (run === generation && !disposed) loading.value = false }
}
function filter() {
  selected.value = null
  images.value = []
  total.value = 0
  if (page.value !== 1) page.value = 1
  else void load()
}
function search() { query.value = searchInput.value.trim().slice(0, 100); filter() }
async function review(decision: 'APPROVE' | 'REJECT') {
  const current = selected.value
  const note = reason.value.trim()
  if (!current || submitting.value || !note) return
  const description = decision === 'APPROVE'
    ? `确认通过“${current.title}”的人工复核，并分级为${approvalRating.value === 'RESTRICTED' ? '限制级（仅主动开启的用户可见）' : '普通内容'}？`
    : `确认拒绝“${current.title}”？图片将保持私密，作者可以看到你填写的原因。`
  try { await ElMessageBox.confirm(description, '确认人工复核', { confirmButtonText: decision === 'APPROVE' ? '确认通过' : '确认拒绝', cancelButtonText: '返回检查', type: 'warning', closeOnClickModal: false }) }
  catch { return }
  if (disposed || selected.value?.id !== current.id || submitting.value) return
  submitting.value = true
  try {
    await request({ url: `/admin/images/${current.id}/review`, method: 'POST', data: { decision, contentRating: approvalRating.value, reason: note, version: current.version }, quiet: true })
    if (disposed) return
    selected.value = null
    reason.value = ''
    emit('changed')
    await load()
    ElMessage.success('人工复核结果已保存')
  } catch (error: any) {
    if (disposed) return
    if (error.response?.status === 409) {
      selected.value = null
      reason.value = ''
      ElMessage.warning('图片状态已更新，请重新打开图片，核对最新内容后复核')
      await load()
    } else ElMessage.error(error.response?.data?.message || '复核结果暂未保存，请稍后重试')
  } finally { submitting.value = false }
}
watch([status, rating], filter)
watch(page, () => void load())
watch(() => props.revision, () => {
  clearTimeout(refreshTimer)
  refreshTimer = setTimeout(() => void load(), 250)
})
void load()
onUnmounted(() => { disposed = true; generation++; controller?.abort(); clearTimeout(refreshTimer) })
</script>

<template>
  <section class="admin-workspace">
    <div class="admin-heading"><div><p class="eyebrow">CONTENT REVIEW</p><h1>内容复核 <span>{{ total }}</span></h1><p>核对原图、AI 结论与具体证据，再决定公开状态和内容分级。</p></div><div class="admin-heading-actions"><span class="admin-scope">管理员工作区 · 原图不受展示开关过滤</span><el-button :loading="loading" :disabled="submitting" @click="load">刷新列表</el-button></div></div>
    <div class="admin-toolbar">
      <label>审核状态<select v-model="status" class="native-select" :disabled="submitting"><option value="review">待复核</option><option value="approved">已通过</option><option value="rejected">未通过</option><option value="processing">处理中</option><option value="all">全部</option></select></label>
      <label>内容分级<select v-model="rating" class="native-select" :disabled="submitting"><option value="all">全部分级</option><option value="GENERAL">普通内容</option><option value="RESTRICTED">限制级</option></select></label>
      <form class="search-form" @submit.prevent="search"><el-input v-model="searchInput" maxlength="100" placeholder="搜索图片标题、介绍或标签" aria-label="搜索待复核图片" clearable :disabled="submitting" @clear="search" /><el-button native-type="submit" :disabled="submitting">搜索</el-button></form>
    </div>
    <div v-loading="loading" class="admin-list">
      <div v-if="failed" class="empty-state"><h3>复核列表暂时无法加载</h3><el-button @click="load">重新加载</el-button></div>
      <p v-else-if="!images.length && !loading" class="admin-empty">当前筛选下没有待处理的图片。</p>
      <div v-else class="admin-image-grid">
        <button v-for="image in images" :key="image.id" class="admin-image-card" :disabled="submitting" @click="pick(image)"><img :src="originalUrl(image.id)" :alt="image.title" loading="lazy" /><div><strong>{{ image.title }}</strong><small>{{ image.nickname }} · #{{ image.id }}</small><span :class="['status-badge', `status-${image.status}`]">{{ label(image.status) }}</span><span v-if="image.contentRating === 'RESTRICTED'" class="restricted-badge">限制级 · 18+</span><small>{{ image.reviewSource === 'MANUAL' ? '当前结果来自人工复核' : '当前结果来自 AI' }}</small></div></button>
      </div>
    </div>
    <el-pagination v-if="total > 20" v-model:current-page="page" :page-size="20" :total="total" layout="prev, pager, next" class="pagination" />
    <el-dialog :model-value="selected !== null" title="人工复核图片" width="min(1100px, 96vw)" :close-on-click-modal="!submitting" :close-on-press-escape="!submitting" :show-close="!submitting" @update:model-value="selected = null">
      <div v-if="selected" class="admin-review-layout">
        <div class="admin-original"><img :src="originalUrl(selected.id)" :alt="selected.title" /><p>复核原图 · {{ selected.width }} × {{ selected.height }}</p></div>
        <div class="admin-review-content">
          <h2>{{ selected.title }}</h2><p class="admin-author">{{ selected.nickname }} · 图片 #{{ selected.id }} · 当前状态：{{ label(selected.status) }}</p>
          <section class="admin-evidence"><h3>作者填写内容</h3><p>{{ selected.userDescription || '未填写图片介绍' }}</p><p v-if="selected.aiGuidance"><strong>AI 引导关键词：</strong>{{ selected.aiGuidance }}</p></section>
          <section class="admin-evidence"><h3>原始 AI 判断 <small>{{ getAiProviderLabel(selected.aiProvider) }}</small></h3><p>结论：{{ label(selected.aiStatus) }}</p><p v-if="selected.aiDescription">{{ selected.aiDescription }}</p><SharedReviewFeedbackPanel v-if="selected.aiStatus === 2 || selected.aiStatus === 3 || selected.aiStatus === 4" :feedback="selected.aiReviewFeedback" :reason="selected.aiFailureReason" :review-required="selected.aiStatus === 4" :service-failure="selected.aiStatus === 3" :heading="selected.aiStatus === 3 ? 'AI 处理未完成' : undefined" /></section>
          <section v-if="selected.manualReviewDecision" class="admin-evidence admin-history"><h3>最近一次人工复核</h3><p>{{ selected.manualReviewDecision === 'APPROVE' ? '通过' : '拒绝' }}<span v-if="selected.manualReviewTime"> · {{ new Date(selected.manualReviewTime).toLocaleString('zh-CN') }}</span></p><p>{{ selected.manualReviewReason }}</p></section>
          <div class="admin-decision"><h3>本次复核结论</h3><label for="admin-content-rating">通过后的内容分级</label><select id="admin-content-rating" v-model="approvalRating" class="native-select" :disabled="submitting"><option value="GENERAL">普通内容</option><option value="RESTRICTED">限制级 · 18+</option></select><label for="admin-review-reason">复核依据与原因 <span>必填，作者可见</span></label><el-input id="admin-review-reason" v-model="reason" type="textarea" :rows="4" maxlength="1000" show-word-limit placeholder="请说明可见事实、适用规则及具体依据，避免仅凭猜测下结论。" :disabled="submitting" /><p>对已通过的图片也可重新复核。明确违规内容应拒绝，内容分级不能替代审核。</p><div class="admin-review-actions"><el-button type="danger" plain :loading="submitting" :disabled="!reason.trim()" @click="review('REJECT')">拒绝公开</el-button><el-button type="primary" :loading="submitting" :disabled="!reason.trim()" @click="review('APPROVE')">通过并设置分级</el-button></div></div>
        </div>
      </div>
    </el-dialog>
  </section>
</template>

<style scoped>
.admin-workspace { padding-top: 35px; }
.admin-heading { display: flex; justify-content: space-between; align-items: flex-end; gap: 20px; }
.admin-heading h1 { margin: 8px 0 12px; font-size: 30px; }
.admin-heading h1 span { font-size: 15px; color: #8d9a81; }
.admin-heading > div > p:last-child, .admin-scope { color: #87927e; font-size: 11px; line-height: 1.9; }
.admin-scope { margin-bottom: 12px; text-align: right; }
.admin-heading-actions { display: flex; align-items: center; gap: 14px; margin-bottom: 12px; }
.admin-heading-actions .admin-scope { margin-bottom: 0; }
.admin-toolbar { display: flex; align-items: flex-end; flex-wrap: wrap; gap: 17px; padding: 22px 0; border-top: 1px solid #e2e7dd; }
.admin-toolbar > label { display: grid; gap: 6px; margin: 0; color: #7c8a73; font-size: 11px; min-width: 140px; }
.admin-toolbar .search-form { margin-left: auto; }
.admin-list { min-height: 230px; }
.admin-empty { padding: 75px 0; text-align: center; color: #89977f; font-size: 13px; }
.admin-image-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 18px; }
.admin-image-card { border: 1px solid #e2e7dd; border-radius: 10px; overflow: hidden; padding: 0; background: white; color: inherit; text-align: left; cursor: pointer; font-family: inherit; }
.admin-image-card > img { display: block; width: 100%; height: 190px; object-fit: contain; background: #edf0e7; }
.admin-image-card > div { padding: 14px; }
.admin-image-card strong, .admin-image-card small { display: block; overflow-wrap: anywhere; }
.admin-image-card strong { font-size: 13px; }
.admin-image-card small { font-size: 10px; margin: 8px 0; color: #8b9882; }
.admin-image-card .restricted-badge { margin-left: 7px; }
.admin-review-layout { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 25px; align-items: start; }
.admin-original { position: sticky; top: 0; }
.admin-original img { width: 100%; max-height: 75vh; object-fit: contain; background: #edf0e7; border-radius: 8px; }
.admin-original p, .admin-author { font-size: 10px; color: #8d9882; line-height: 1.8; }
.admin-review-content { min-width: 0; }
.admin-review-content h2 { margin: 0 0 8px; font-size: 22px; overflow-wrap: anywhere; }
.admin-review-content h3 { font-size: 12px; margin: 0 0 10px; font-weight: 600; }
.admin-review-content h3 small { font-weight: 400; margin-left: 9px; color: #8a9780; }
.admin-evidence { padding: 14px 0; border-bottom: 1px solid #e4e8df; }
.admin-evidence > p { font-size: 12px; line-height: 1.9; color: #78856e; white-space: pre-wrap; overflow-wrap: anywhere; }
.admin-history { background: #f7f8f2; padding: 14px; margin-top: 15px; border-radius: 8px; }
.admin-decision { padding-top: 20px; }
.admin-decision label { display: block; margin: 14px 0 8px; color: #5b6d51; font-size: 12px; }
.admin-decision label span, .admin-decision > p { color: #91997f; font-size: 10px; line-height: 1.8; }
.admin-review-actions { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 15px; }
.admin-review-actions :deep(.el-button + .el-button) { margin-left: 0; }
@media (max-width: 850px) { .admin-heading { display: block; } .admin-scope { display: block; text-align: left; } .admin-image-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } .admin-toolbar .search-form { width: 100%; } .admin-review-layout { grid-template-columns: 1fr; } .admin-original { position: static; } .admin-original img { max-height: 45vh; } }
</style>
