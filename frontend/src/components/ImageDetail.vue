<script setup lang="ts">
import { computed, nextTick, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { request } from '../api'
import { getAiProviderLabel, hasAiExplanation } from '../ai'
import { useAuthStore } from '../stores/auth'
import { useContentPreferencesStore } from '../stores/contentPreferences'
import { statusLabels, type Comment, type ImageComposeInput, type ImageInfo } from '../types'
import ComposeFields from './ComposeFields.vue'
import AiExplanationPreview from './AiExplanationPreview.vue'
import SharedReviewFeedbackPanel from './SharedReviewFeedbackPanel.vue'
import { useAiExplanationPreview } from '../composables/useAiExplanationPreview'
import ImageCropDialog from './ImageCropDialog.vue'
import { MAX_SOURCE_BYTES, type EditedImage } from '../imageEditing'

const selectedId = defineModel<number | null>({ required: true })
const props = defineProps<{ revision: number; visibilityRevision?: number }>()
const emit = defineEmits<{ changed: []; profile: [userId: number] }>()
const auth = useAuthStore()
const preferences = useContentPreferencesStore()
const image = ref<ImageInfo | null>(null)
const publicationImages = ref<ImageInfo[]>([])
const publicationFailed = ref(false)
const selectedPosition = computed(() => Math.max(0, publicationImages.value.findIndex(item => item.id === image.value?.id)))
const groupDrafts = computed(() => publicationImages.value.filter(item => !item.publishRequested))
const comments = ref<Comment[]>([])
const content = ref('')
const busy = ref(false)
const failed = ref(false)
const acting = ref(false)
const sending = ref(false)
const editing = ref(false), savingText = ref(false)
const textForm = reactive({ title: '', description: '' })
const draftForm = ref<ImageComposeInput>({ title: '', description: '', generateAiDescription: true, restrictedSubmission: false, aiGuidance: '' })
const draftAction = ref<'save' | 'publish' | 'group' | null>(null)
const revising = ref(false), replacing = ref(false)
const replacementPicker = ref<HTMLInputElement>()
const editingImage = ref(false)
const replacementSource = ref<File | null>(null)
const replacementTargetId = ref<number | null>(null)
const failedCommentAvatars = ref(new Set<string>())
const isDraft = computed(() => !!image.value && !image.value.publishRequested)
const aiPreview = useAiExplanationPreview(draftForm, () => isDraft.value ? image.value?.id ?? null : null)
const isOwner = computed(() => image.value?.userId === auth.user?.id)
const isPublic = computed(() => !!image.value?.publishRequested && image.value.status === 1)
const draftDirty = computed(() => !!image.value && isDraft.value && (
  draftForm.value.title !== image.value.title || draftForm.value.description !== image.value.userDescription ||
  draftForm.value.generateAiDescription !== image.value.generateAiDescription || draftForm.value.aiGuidance !== image.value.aiGuidance ||
  draftForm.value.restrictedSubmission !== image.value.restrictedSubmission
))
const draftBusy = computed(() => draftAction.value !== null || revising.value || replacing.value || editingImage.value)
const hasReviewFeedback = computed(() => !!image.value?.reviewFeedback || !!image.value?.failureReason)
const isRevisedDraft = computed(() => isDraft.value && hasReviewFeedback.value)
const showAiExplanation = computed(() => hasAiExplanation(image.value))
const commentList = ref<HTMLElement>()
let generation = 0
let refreshTimer: ReturnType<typeof setTimeout> | undefined
let controller: AbortController | undefined

async function load() {
  const id = selectedId.value
  if (id === null || draftBusy.value || !preferences.ready) return
  const run = ++generation
  controller?.abort()
  const abort = new AbortController()
  controller = abort
  failed.value = false
  try {
    const result = await request<ImageInfo>({ url: `/images/${id}`, quiet: true, signal: abort.signal })
    if (run !== generation || selectedId.value !== id || abort.signal.aborted) return
    if (!preferences.canShow(result)) { image.value = null; selectedId.value = null; return }
    const preserveDraft = image.value?.id === result.id && !result.publishRequested && isDraft.value && (draftDirty.value || aiPreview.hasSession)
    if (image.value?.id === result.id && image.value.url !== result.url) aiPreview.clear()
    image.value = result
    if (!editing.value) { textForm.title = result.title; textForm.description = result.userDescription }
    if (!preserveDraft) resetDraftForm(result)
    // Always refresh the visible members: an asynchronous review may add or remove one.
    publicationImages.value = []
    publicationFailed.value = false
    if (result.publicationId) {
      try {
        const members = await request<ImageInfo[]>({ url: `/images/${id}/publication`, quiet: true, signal: abort.signal })
        if (run !== generation || selectedId.value !== id || abort.signal.aborted) return
        publicationImages.value = members.filter(preferences.canShow)
      } catch {
        if (run !== generation || selectedId.value !== id || abort.signal.aborted) return
        publicationFailed.value = true
        publicationImages.value = [result]
      }
    } else publicationImages.value = [result]
    if (result.publishRequested && result.status === 1) {
      const rows = await request<Comment[]>({ url: `/images/${id}/comments`, quiet: true, signal: abort.signal })
      if (run === generation && selectedId.value === id) {
        const changed = rows.at(-1)?.id !== comments.value.at(-1)?.id
        comments.value = rows
        if (changed) await scrollComments()
      }
    } else comments.value = []
  } catch (error: any) {
    if (run !== generation || selectedId.value !== id || abort.signal.aborted) return
    failed.value = true
    if (selectedId.value === id && error.response?.status === 404) {
      selectedId.value = null
      ElMessage.info('图片已删除或暂不可见')
      emit('changed')
    }
  }
}
function resetDraftForm(current: ImageInfo) {
  draftForm.value = { title: current.title, description: current.userDescription, generateAiDescription: current.generateAiDescription, restrictedSubmission: !!current.restrictedSubmission, aiGuidance: current.aiGuidance }
  aiPreview.hydrate(current)
}
function commentAvatarFailed(url: string) { failedCommentAvatars.value.add(url) }
async function scrollComments() {
  await nextTick()
  commentList.value?.scrollTo({ top: commentList.value.scrollHeight, behavior: 'smooth' })
}
watch(selectedId, async id => {
  editingImage.value = false
  replacementSource.value = null
  replacementTargetId.value = null
  generation++
  controller?.abort()
  aiPreview.clear()
  failedCommentAvatars.value.clear()
  image.value = null
  publicationImages.value = []
  publicationFailed.value = false
  comments.value = []
  content.value = ''
  editing.value = false
  if (id !== null) {
    busy.value = true
    try { await load() } finally { busy.value = false }
  }
})
watch(() => props.revision, () => {
  clearTimeout(refreshTimer)
  refreshTimer = setTimeout(load, 250)
})
watch(() => props.visibilityRevision, () => {
  generation++
  controller?.abort()
  publicationImages.value = []
  comments.value = []
  void load()
}, { flush: 'sync' })
async function selectMember(id: number) {
  if (id === selectedId.value || draftBusy.value || acting.value || sending.value || savingText.value || aiPreview.busy) return
  const previousId = selectedId.value
  if (draftDirty.value || (isDraft.value && aiPreview.hasSession) || (editing.value && image.value &&
      (textForm.title !== image.value.title || textForm.description !== image.value.userDescription))) {
    try {
      await ElMessageBox.confirm('当前图片还有未保存的修改，切换后这些修改将丢失。', '切换图片',
        { confirmButtonText: '放弃修改并切换', cancelButtonText: '继续编辑', type: 'warning' })
    } catch { return }
  }
  if (selectedId.value !== previousId || !publicationImages.value.some(item => item.id === id) ||
      draftBusy.value || acting.value || sending.value || savingText.value || aiPreview.busy) return
  selectedId.value = id
}
async function publishGroup() {
  if (!image.value || !isDraft.value || !isOwner.value || groupDrafts.value.length < 2 || publicationFailed.value ||
      draftBusy.value || acting.value || aiPreview.busy || aiPreview.publishBlocked || !draftForm.value.title.trim()) return
  const id = image.value.id
  const data = { images: groupDrafts.value.map(item => ({ id: item.id, content: item.id === id ? {
    ...draftForm.value, title: draftForm.value.title.trim(), description: draftForm.value.description.trim(),
    aiGuidance: draftForm.value.aiGuidance.trim(),
    ...(aiPreview.token ? { aiPreviewToken: aiPreview.token } : {}),
    discardAiPreview: !!item.aiPreviewAdopted && !aiPreview.adopted,
  } : {
    title: item.title, description: item.userDescription, generateAiDescription: item.generateAiDescription,
    restrictedSubmission: item.restrictedSubmission, aiGuidance: item.aiGuidance,
  } })) }
  draftAction.value = 'group'
  generation++
  controller?.abort()
  clearTimeout(refreshTimer)
  try {
    const result = await request<{ images: ImageInfo[] }>({ url: `/images/${id}/publication/publish`, method: 'POST', data })
    const updated = result.images.find(item => item.id === id)
    if (selectedId.value === id && updated) { image.value = updated; resetDraftForm(updated) }
    emit('changed')
    ElMessage.success(`本组 ${result.images.length} 张图片已提交，审核与解释将逐张更新`)
  } catch (error) { aiPreview.reportSubmissionError(error) }
  finally { draftAction.value = null; if (selectedId.value === id) void load() }
}
async function like() {
  if (!image.value || !isPublic.value || acting.value) return
  acting.value = true
  const current = image.value
  try {
    const result = await request<{ liked: boolean; likeCount: number }>({ url: `/images/${current.id}/like`, method: current.liked ? 'DELETE' : 'PUT' })
    if (image.value?.id === current.id) Object.assign(image.value, result)
    emit('changed')
  } catch { /* Reported by the interceptor. */ }
  finally { acting.value = false }
}
async function sendComment() {
  if (!image.value || !isPublic.value || !content.value.trim() || sending.value) return
  sending.value = true
  const id = image.value.id
  try {
    await request({ url: `/images/${id}/comments`, method: 'POST', data: { content: content.value.trim() } })
    if (selectedId.value === id) content.value = ''
    await load()
    emit('changed')
  } catch { /* Keep the comment draft. */ }
  finally { sending.value = false }
}
async function retry() {
  if (!image.value?.publishRequested || !isOwner.value || acting.value || draftBusy.value) return
  acting.value = true
  try {
    await request({ url: `/images/${image.value.id}/retry`, method: 'POST' })
    await load()
    emit('changed')
  } catch { /* Reported by the interceptor. */ }
  finally { acting.value = false }
}
async function revise() {
  if (!image.value || !isOwner.value || !image.value.publishRequested || ![2, 3, 4].includes(image.value.status) || draftBusy.value || acting.value) return
  const id = image.value.id
  revising.value = true
  generation++
  clearTimeout(refreshTimer)
  aiPreview.clear()
  editing.value = false
  try {
    const updated = await request<ImageInfo>({ url: `/images/${id}/revise`, method: 'POST' })
    if (selectedId.value === id) { generation++; image.value = updated; resetDraftForm(updated) }
    emit('changed')
    ElMessage.success('已转为私密草稿，修改内容或替换图片后即可重新提交')
  } catch { /* Keep the existing image and review feedback. */ }
  finally { revising.value = false }
}
function replaceFile(event: Event) {
  const picker = event.target as HTMLInputElement
  const file = picker.files?.[0]
  picker.value = ''
  if (!file || !image.value || !isDraft.value || !isOwner.value || draftBusy.value || acting.value || aiPreview.busy) return
  if (file.size > MAX_SOURCE_BYTES) {
    ElMessage.warning('原图最多 50MB，请先缩小原图后选择')
    return
  }
  replacementSource.value = file
  replacementTargetId.value = image.value.id
  editingImage.value = true
}
watch(editingImage, open => {
  if (!open) { replacementSource.value = null; replacementTargetId.value = null }
}, { flush: 'sync' })
async function applyReplacement(result: EditedImage) {
  if (!image.value || !editingImage.value || image.value.id !== replacementTargetId.value || !isDraft.value
    || !isOwner.value || replacing.value || draftAction.value || acting.value || aiPreview.busy) return
  const id = image.value.id
  editingImage.value = false
  replacing.value = true
  generation++
  controller?.abort()
  clearTimeout(refreshTimer)
  const data = new FormData()
  data.append('file', result.file)
  try {
    const updated = await request<ImageInfo>({ url: `/images/${id}/file`, method: 'POST', data, timeout: 60000 })
    if (selectedId.value === id) {
      generation++
      image.value = updated
      // Text edits belong to the local form; replacing the file must not restore saved metadata.
      aiPreview.clear()
    }
    emit('changed')
    ElMessage.success(draftForm.value.generateAiDescription ? '图片已替换，填写中的文字已保留。请重新预览后选择采用' : '图片已替换，填写中的文字已保留，可继续提交审核')
  } catch { /* Preserve local text and the previous image if replacement fails. */ }
  finally { replacing.value = false }
}
async function remove() {
  if (!image.value || !isOwner.value || acting.value || draftBusy.value) return
  const id = image.value.id
  const draft = isDraft.value
  try { await ElMessageBox.confirm(draft ? '删除后，这份草稿将从个人仓库中移除。' : '删除后，这张图片将从图库中移除。', draft ? '删除草稿' : '删除图片', { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' }) }
  catch { return }
  if (selectedId.value !== id || draftBusy.value) return
  acting.value = true
  try {
    await request({ url: `/images/${id}`, method: 'DELETE' })
    if (selectedId.value === id) selectedId.value = null
    emit('changed')
    ElMessage.success(draft ? '草稿已删除' : '图片已删除')
  } catch { /* Reported by the interceptor. */ }
  finally { acting.value = false }
}
async function saveDraft(action: 'save' | 'publish') {
  if (!image.value || !isDraft.value || !isOwner.value || draftBusy.value || acting.value || aiPreview.busy || !draftForm.value.title.trim()) return
  if (action === 'publish' && aiPreview.publishBlocked) return
  const id = image.value.id
  draftAction.value = action
  generation++
  clearTimeout(refreshTimer)
  const data: ImageComposeInput = {
    title: draftForm.value.title.trim(), description: draftForm.value.description.trim(),
    generateAiDescription: draftForm.value.generateAiDescription, aiGuidance: draftForm.value.aiGuidance.trim(),
    restrictedSubmission: draftForm.value.restrictedSubmission,
    ...(aiPreview.token ? { aiPreviewToken: aiPreview.token } : {}),
    discardAiPreview: !!image.value.aiPreviewAdopted && !aiPreview.adopted
  }
  try {
    const updated = await request<ImageInfo>({ url: `/images/${id}/${action === 'save' ? 'draft' : 'publish'}`, method: action === 'save' ? 'PUT' : 'POST', data })
    if (selectedId.value === id) { generation++; image.value = updated; resetDraftForm(updated) }
    emit('changed')
    ElMessage.success(action === 'save' ? '草稿已保存到个人仓库，仅自己可见' : updated.status === 1 ? updated.contentRating === 'RESTRICTED' ? '灵感已发布并归为限制级，开启限制级展示后可查看' : '灵感已发布' : '已提交发布，审核结果会自动更新')
  } catch (error) { aiPreview.reportSubmissionError(error) }
  finally {
    draftAction.value = null
    if (action === 'publish' && selectedId.value === id) void load()
  }
}
async function saveText() {
  if (!image.value || isDraft.value || !isOwner.value || savingText.value || !textForm.title.trim()) return
  savingText.value = true
  const id = image.value.id
  try {
    const updated = await request<ImageInfo>({ url: `/images/${id}/text`, method: 'PUT', data: textForm })
    if (selectedId.value === id) { generation++; image.value = updated; editing.value = false }
    emit('changed'); ElMessage.success('图片文字已保存')
  } catch { /* Preserve the author draft. */ }
  finally { savingText.value = false }
}
onUnmounted(() => { generation++; controller?.abort(); clearTimeout(refreshTimer) })
</script>

<template>
  <el-dialog :model-value="selectedId !== null" width="min(1140px, 96vw)" class="detail-dialog" :title="isDraft ? '个人仓库 · 编辑草稿' : '图片故事'" :close-on-click-modal="!draftBusy" :close-on-press-escape="!draftBusy" :show-close="!draftBusy" @update:model-value="selectedId = null">
    <div v-loading="busy" class="detail-content">
      <div v-if="failed && !image" class="empty-state"><h3>图片暂时没有连接上</h3><p>请稍后重试。</p><el-button @click="load">重新加载</el-button></div>
      <template v-if="image">
        <div class="detail-gallery">
          <div class="detail-visual"><img :src="image.url" :alt="showAiExplanation ? image.aiDescription : image.title" /></div>
          <template v-if="publicationImages.length > 1">
            <div class="publication-caption"><strong>{{ selectedPosition + 1 }} / {{ publicationImages.length }}</strong><span>{{ isOwner ? '逐张查看解释、审核进度与评论' : '解释与评论对应当前图片' }}</span></div>
            <nav class="publication-thumbnails" aria-label="同组图片">
              <button v-for="(member, index) in publicationImages" :key="member.id" type="button" :class="{ active: member.id === image.id }" :aria-current="member.id === image.id ? 'true' : undefined" :aria-label="`查看本组第 ${index + 1} 张图片`" :disabled="draftBusy || acting || sending || savingText || aiPreview.busy" @click="selectMember(member.id)">
                <img :src="member.url" :alt="`第 ${index + 1} 张：${member.title}`" />
                <span v-if="isOwner">{{ !member.publishRequested ? '草稿' : member.status === 0 && !member.generateAiDescription ? '审核中' : statusLabels[member.status] }}</span><span v-else>{{ index + 1 }}</span>
              </button>
            </nav>
          </template>
          <p v-if="publicationFailed" class="publication-retry">同组图片暂时无法加载。<button type="button" class="text-button" :disabled="draftBusy" @click="load">重试</button></p>
        </div>
        <div class="detail-info">
          <div class="detail-author"><button class="avatar author-link" aria-label="查看作者主页" :disabled="draftBusy" @click="emit('profile', image.userId)"><img v-if="image.userAvatar" :src="image.userAvatar" alt="作者头像" /><span v-else>{{ image.nickname.slice(0, 1) }}</span></button><div><button class="author-name" :disabled="draftBusy" @click="emit('profile', image.userId)">{{ image.nickname }} ↗</button><small>{{ new Date(image.createTime).toLocaleDateString('zh-CN') }} · {{ image.width }} × {{ image.height }}</small></div></div>
          <h2 v-if="!isDraft">{{ image.title }}</h2>
          <span :class="['status-badge', isDraft ? 'status-draft' : `status-${image.status}`]">{{ isDraft ? '仓库草稿 · 仅自己可见' : (image.status === 0 && !image.generateAiDescription ? '内容审核中' : statusLabels[image.status]) }}</span>
          <p v-if="image.contentRating === 'RESTRICTED'" class="detail-rating-note"><span class="restricted-badge">限制级 · 18+</span> 仅向开启限制级展示的用户显示。</p>
          <p v-if="image.reviewSource === 'MANUAL'" class="manual-review-note">人工复核{{ image.status === 1 ? '已通过' : image.status === 2 ? '未通过' : '结果' }}：{{ image.manualReviewReason || '已由管理员复核' }}</p>
          <SharedReviewFeedbackPanel v-if="isOwner && (image.reviewSource !== 'MANUAL' || isDraft) && ((image.publishRequested && [2, 4].includes(image.status)) || (hasReviewFeedback && (isDraft || image.status === 3)))" :feedback="image.reviewSource === 'MANUAL' && !isDraft ? null : image.reviewFeedback" :reason="image.reviewSource === 'MANUAL' && !isDraft ? image.manualReviewReason : image.failureReason" :previous="isDraft" :review-required="image.status === 4" :service-failure="!image.reviewFeedback && (image.status === 3 || isDraft)" :heading="image.reviewSource === 'MANUAL' && !isDraft ? '人工复核未通过' : image.status === 3 ? '本次处理未完成' : undefined" />
          <form v-if="isDraft && isOwner" class="draft-editor" @submit.prevent="saveDraft('save')">
            <div class="draft-replace-image">
              <input ref="replacementPicker" class="visually-hidden" type="file" accept="image/jpeg,image/png" aria-label="选择替换图片" :disabled="draftBusy || acting || aiPreview.busy" @change="replaceFile" />
              <el-button :loading="replacing" :disabled="draftBusy || acting || aiPreview.busy" @click="replacementPicker?.click()">替换 / 裁剪图片</el-button>
              <span>JPEG、PNG 原图最多 50MB，可先裁剪压缩<br />保留填写中的文字，替换成功后取消旧 AI 预览</span>
            </div>
            <ComposeFields v-model="draftForm" id-prefix="draft-image" :disabled="draftBusy || acting"><template #ai-preview><AiExplanationPreview :state="aiPreview" :disabled="draftBusy || acting" /></template></ComposeFields>
            <p v-if="image.aiPreviewAdopted && !aiPreview.adopted" class="draft-note">原先采用的解释已取消。保存后会移除旧解释，你可以重新预览并选择。</p>
            <p class="draft-note">草稿与已采用的解释仅自己可见。保存不会额外调用 AI，发布时将保留你采用的这版内容。</p>
            <p v-if="groupDrafts.length > 1" class="draft-note">整组发布会提交本张填写中的内容，以及其余图片已保存的设置。</p>
            <div class="draft-actions"><el-button native-type="submit" :loading="draftAction === 'save'" :disabled="draftBusy || acting || aiPreview.busy || !draftForm.title.trim()">保存当前草稿</el-button><el-button :type="groupDrafts.length > 1 ? 'default' : 'primary'" :loading="draftAction === 'publish'" :disabled="draftBusy || acting || aiPreview.busy || aiPreview.publishBlocked || !draftForm.title.trim()" @click="saveDraft('publish')">{{ isRevisedDraft ? '重新提交审核' : groupDrafts.length > 1 ? '仅发布当前图片' : '发布灵感 ↗' }}</el-button><el-button v-if="groupDrafts.length > 1" type="primary" :loading="draftAction === 'group'" :disabled="draftBusy || acting || aiPreview.busy || aiPreview.publishBlocked || !draftForm.title.trim() || publicationFailed" @click="publishGroup">发布本组 {{ groupDrafts.length }} 张草稿 ↗</el-button></div>
          </form>
          <template v-else>
            <div :class="['story-comparison', { 'author-only': !showAiExplanation }]"><div class="author-story"><p class="mini-label">✎ 作者的图片介绍</p><p>{{ image.userDescription || '作者还没有补充介绍。' }}</p></div><section v-if="showAiExplanation" class="ai-story" aria-label="AI 解读"><p class="mini-label">✦ AI 解读 <span v-if="image.aiProvider">· {{ getAiProviderLabel(image.aiProvider) }}</span></p><p>{{ image.aiDescription }}</p><p v-if="isOwner && image.aiGuidance" class="guidance-summary">引导关键词：{{ image.aiGuidance }}</p></section></div>
            <form v-if="editing && isOwner" class="image-text-editor" @submit.prevent="saveText"><label for="edit-image-title">标题</label><el-input id="edit-image-title" v-model="textForm.title" maxlength="80" /><label for="edit-image-description">图片介绍</label><el-input id="edit-image-description" v-model="textForm.description" type="textarea" :rows="4" maxlength="2000" show-word-limit /><div><el-button native-type="submit" type="primary" :loading="savingText" :disabled="!textForm.title.trim()">保存文字</el-button><el-button :disabled="savingText" @click="editing = false">取消</el-button></div></form>
            <div class="tag-list"><span v-for="tag in image.aiTags" :key="tag"># {{ tag }}</span></div>
          </template>
          <div class="detail-actions">
            <el-button v-if="isPublic" :type="image.liked ? 'primary' : 'default'" :loading="acting" @click="like">{{ image.liked ? '♥ 已喜欢' : '♡ 喜欢' }} · {{ image.likeCount }}</el-button>
            <el-button v-if="image.publishRequested && [2, 3, 4].includes(image.status) && isOwner" :loading="revising" :disabled="draftBusy || acting" type="primary" @click="revise">修改并重新提交</el-button>
            <el-button v-if="image.publishRequested && image.status === 3 && isOwner" :loading="acting" :disabled="draftBusy || acting" @click="retry">{{ image.generateAiDescription ? '直接重试识别' : '直接重试审核' }}</el-button>
            <el-button v-if="isOwner && !isDraft && ![2, 3, 4].includes(image.status)" :disabled="acting || draftBusy || savingText" text @click="editing = !editing">{{ editing ? '收起文字编辑' : '编辑文字' }}</el-button>
            <el-button v-if="isOwner" :disabled="acting || draftBusy" text type="danger" @click="remove">{{ isDraft ? '删除草稿' : '删除图片' }}</el-button>
          </div>
          <template v-if="isPublic">
            <div class="comments-heading"><h3>聊聊这份灵感 <span>{{ image.commentCount }}</span></h3><span class="live-caption">实时更新</span></div>
            <div ref="commentList" class="comment-list" aria-live="polite">
              <p v-if="!comments.length" class="muted empty-comments">还没有评论，分享你的第一感受吧。</p>
              <div v-for="comment in comments" :key="comment.id" class="comment-item"><button class="avatar small comment-avatar" :aria-label="`查看 ${comment.nickname} 的主页`" @click="emit('profile', comment.userId)"><img v-if="comment.avatar && !failedCommentAvatars.has(comment.avatar)" :src="comment.avatar" :alt="`${comment.nickname} 的头像`" @error="commentAvatarFailed(comment.avatar)" /><span v-else>{{ comment.nickname.slice(0, 1) }}</span></button><div><button class="comment-author" @click="emit('profile', comment.userId)">{{ comment.nickname }}</button><p>{{ comment.content }}</p><small>{{ new Date(comment.createTime).toLocaleString('zh-CN') }}</small></div></div>
            </div>
            <form class="comment-form" @submit.prevent="sendComment"><el-input v-model="content" maxlength="500" placeholder="写下你的想法…" aria-label="评论内容" /><el-button native-type="submit" type="primary" :loading="sending" :disabled="!content.trim()">发送</el-button></form>
          </template>
        </div>
      </template>
    </div>
  </el-dialog>
  <ImageCropDialog v-model="editingImage" :file="replacementSource" @applied="applyReplacement" />
</template>

<style scoped>
.detail-gallery { min-width: 0; }
.publication-caption { display: flex; align-items: center; gap: 12px; margin: 15px 0 10px; font-size: 11px; color: #829078; }
.publication-caption strong { color: #3c6248; font-size: 13px; }
.publication-thumbnails { display: flex; gap: 9px; overflow-x: auto; padding: 3px 2px 8px; }
.publication-thumbnails button { position: relative; flex: 0 0 78px; width: 78px; height: 88px; padding: 0; border: 2px solid transparent; border-radius: 8px; overflow: hidden; background: #edf1e8; cursor: pointer; }
.publication-thumbnails button.active { border-color: #527a5b; box-shadow: 0 0 0 2px #dce7d6; }
.publication-thumbnails button:disabled { cursor: default; opacity: .65; }
.publication-thumbnails img { width: 100%; height: 100%; object-fit: cover; }
.publication-thumbnails span { position: absolute; bottom: 0; left: 0; right: 0; padding: 4px 2px; color: #fff; background: #253b34dd; font-size: 10px; }
.publication-retry { color: #8b856d; font-size: 11px; }
.draft-editor { margin-top: 10px; }
.draft-note { margin: 17px 0; color: #8b947f; font-size: 11px; line-height: 1.9; }
.draft-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.draft-actions :deep(.el-button + .el-button) { margin-left: 0; }
.draft-replace-image { display: flex; align-items: center; gap: 12px; margin-bottom: 6px; }
.draft-replace-image > span { color: #899181; font-size: 10px; line-height: 1.8; }
.detail-actions { flex-wrap: wrap; gap: 10px; }
.detail-actions :deep(.el-button + .el-button) { margin-left: 0; }
.story-comparison .ai-story > p:not(.mini-label) { color: #7c8d73; line-height: 1.8; font-size: 12px; white-space: pre-wrap; overflow-wrap: anywhere; }
.guidance-summary { padding-top: 9px; border-top: 1px solid #e4e9df; font-size: 11px; color: #839176; }
.comment-avatar { border: 0; padding: 0; cursor: pointer; overflow: hidden; flex-shrink: 0; }
.comment-avatar img { display: block; width: 100%; height: 100%; object-fit: cover; }
.comment-author { border: 0; padding: 0; background: none; color: inherit; font-family: inherit; font-size: 12px; font-weight: 600; cursor: pointer; }
</style>
