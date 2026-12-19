<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { request } from '../api'
import type { BatchUploadResult, ImageComposeInput, ImageInfo } from '../types'
import ImageCropDialog from './ImageCropDialog.vue'
import UploadImageSettings, { type UploadPreviewStatus } from './UploadImageSettings.vue'
import { MAX_SOURCE_BYTES, type EditedImage } from '../imageEditing'

interface UploadItem {
  id: number
  file: File
  source: File
  url: string
  size: string
  form: ImageComposeInput
  preview: UploadPreviewStatus
}
const MAX_IMAGES = 5
const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ uploaded: [image: ImageInfo] }>()
const items = ref<UploadItem[]>([])
const title = ref('')
const description = ref('')
const restrictedSubmission = ref(false)
const busy = ref(false)
const action = ref<'DRAFT' | 'PUBLISH' | null>(null)
const picker = ref<HTMLInputElement>()
const editorVisible = ref(false)
const cropSource = ref<File | null>(null)
const cropTargetId = ref<number | null>(null)
const pendingSources = ref<File[]>([])
const settings = new Map<number, { reportSubmissionError: (cause: unknown) => void }>()
let nextId = 0
let queueGeneration = 0
const operationBusy = computed(() => busy.value || editorVisible.value || pendingSources.value.length > 0)
const anyPreviewBusy = computed(() => items.value.some(item => item.preview.busy))
const publishBlocked = computed(() => items.value.some(item => item.preview.publishBlocked))
const canSubmit = computed(() => items.value.length > 0 && items.value.length <= MAX_IMAGES && !!title.value.trim() && !operationBusy.value && !anyPreviewBusy.value)

watch(visible, open => {
  if (!open) {
    queueGeneration++
    pendingSources.value = []
    editorVisible.value = false
  }
}, { flush: 'sync' })
watch(editorVisible, open => {
  if (open) return
  cropSource.value = null
  cropTargetId.value = null
  const run = queueGeneration
  void nextTick(() => { if (run === queueGeneration && visible.value) startNextCrop() })
}, { flush: 'sync' })

function clear() {
  queueGeneration++
  pendingSources.value = []
  editorVisible.value = false
  cropSource.value = null
  cropTargetId.value = null
  for (const item of items.value) URL.revokeObjectURL(item.url)
  items.value = []
  settings.clear()
  title.value = ''
  description.value = ''
  restrictedSubmission.value = false
  if (picker.value) picker.value.value = ''
}
function startNextCrop() {
  if (!visible.value || busy.value || editorVisible.value) return
  const source = pendingSources.value.shift()
  if (!source) return
  cropTargetId.value = null
  cropSource.value = source
  editorVisible.value = true
}
function choose(values: File[]) {
  if (!values.length || operationBusy.value || anyPreviewBusy.value) return
  const remaining = MAX_IMAGES - items.value.length
  if (remaining <= 0) { ElMessage.warning('一次最多发布 5 张图片，请先移除已有图片'); return }
  const valid = values.filter(value => value.size <= MAX_SOURCE_BYTES)
  if (valid.length !== values.length) ElMessage.warning('已跳过超过 50MB 的原图，请缩小后重新选择')
  if (valid.length > remaining) ElMessage.warning(`一次最多发布 5 张图片，本次只处理前 ${remaining} 张`)
  pendingSources.value = valid.slice(0, remaining)
  startNextCrop()
}
function applyEdited(result: EditedImage) {
  if (!visible.value || !editorVisible.value || !cropSource.value || busy.value) return
  const source = cropSource.value
  const targetId = cropTargetId.value
  const target = targetId === null ? undefined : items.value.find(item => item.id === targetId)
  if (targetId !== null && !target) return
  if (!target && items.value.length >= MAX_IMAGES) return
  const url = URL.createObjectURL(result.file)
  const size = `${result.width} × ${result.height} · ${(result.file.size / 1024 / 1024).toFixed(2)} MB`
  if (target) {
    URL.revokeObjectURL(target.url)
    target.file = result.file
    target.source = source
    target.url = url
    target.size = size
    // Clear immediately so a same-tick submit cannot reuse the previous file's token.
    target.preview = { busy: false, publishBlocked: false, token: '' }
  } else {
    items.value.push({
      id: ++nextId, file: result.file, source, url, size,
      form: { title: '', description: '', generateAiDescription: true, restrictedSubmission: restrictedSubmission.value, aiGuidance: '' },
      preview: { busy: false, publishBlocked: false, token: '' },
    })
  }
  if (!title.value.trim()) title.value = source.name.replace(/\.[^.]+$/, '').slice(0, 80)
  editorVisible.value = false
}
function editAgain(id: number) {
  const item = items.value.find(value => value.id === id)
  if (!item || operationBusy.value || anyPreviewBusy.value) return
  cropTargetId.value = id
  cropSource.value = item.source
  editorVisible.value = true
}
function remove(id: number) {
  if (operationBusy.value || anyPreviewBusy.value) return
  const index = items.value.findIndex(item => item.id === id)
  if (index < 0) return
  URL.revokeObjectURL(items.value[index]!.url)
  items.value.splice(index, 1)
  settings.delete(id)
}
function move(id: number, direction: -1 | 1) {
  if (operationBusy.value || anyPreviewBusy.value) return
  const index = items.value.findIndex(item => item.id === id)
  const destination = index + direction
  if (index < 0 || destination < 0 || destination >= items.value.length) return
  const [item] = items.value.splice(index, 1)
  if (item) items.value.splice(destination, 0, item)
}
function updatePreview(id: number, state: UploadPreviewStatus) {
  const item = items.value.find(value => value.id === id)
  if (item) item.preview = state
}
function setSettingsRef(id: number, value: unknown) {
  if (value) settings.set(id, value as { reportSubmissionError: (cause: unknown) => void })
  else settings.delete(id)
}
function onPick(event: Event) {
  const input = event.target as HTMLInputElement
  choose(Array.from(input.files || []))
  input.value = ''
}
function drop(event: DragEvent) { choose(Array.from(event.dataTransfer?.files || [])) }
async function upload(disposition: 'DRAFT' | 'PUBLISH') {
  if (!canSubmit.value || (disposition === 'PUBLISH' && publishBlocked.value)) return
  busy.value = true
  action.value = disposition
  const data = new FormData()
  for (const item of items.value) data.append('files', item.file)
  data.append('metadata', new Blob([JSON.stringify({
    title: title.value.trim(), description: description.value.trim(), disposition,
    restrictedSubmission: restrictedSubmission.value,
    images: items.value.map(item => ({
      generateAiDescription: item.form.generateAiDescription,
      aiGuidance: item.form.aiGuidance.trim(),
      ...(item.preview.token ? { aiPreviewToken: item.preview.token } : {}),
    })),
  })], { type: 'application/json' }))
  try {
    const result = await request<BatchUploadResult>({ url: '/images/batch', method: 'POST', data, timeout: 120000 })
    const first = result.images[0]
    if (!first) throw new Error('发布结果为空，请刷新个人主页确认')
    visible.value = false
    emit('uploaded', first)
    ElMessage.success(disposition === 'DRAFT' ? `已将 ${result.images.length} 张图片存入个人主页仓库` : `已提交 ${result.images.length} 张图片，审核与解释结果会逐张更新`)
  } catch (error) {
    for (const component of settings.values()) component.reportSubmissionError(error)
  } finally { busy.value = false; action.value = null }
}
onUnmounted(clear)
</script>

<template>
  <el-dialog v-model="visible" title="创作一份灵感" class="batch-upload-dialog" top="5vh" width="min(760px, 96vw)" :close-on-click-modal="!operationBusy" :close-on-press-escape="!operationBusy" :show-close="!operationBusy" @closed="clear">
    <p class="muted upload-intro">一份作品可放 1–5 张图片，每张都能单独裁剪、设置 AI 解释与引导方向。</p>
    <input ref="picker" class="visually-hidden" type="file" multiple accept="image/jpeg,image/png" aria-label="选择一至五张图片" :disabled="operationBusy || anyPreviewBusy || items.length >= MAX_IMAGES" @change="onPick" />
    <button class="drop-zone batch-drop-zone" type="button" :disabled="operationBusy || anyPreviewBusy || items.length >= MAX_IMAGES" @click="picker?.click()" @dragover.prevent @drop.prevent="drop">
      <span class="upload-symbol">＋</span><strong>{{ items.length ? '继续添加图片' : '点击选择，或将多张图片拖到这里' }}</strong><span>{{ items.length }} / 5 张 · JPEG、PNG 原图每张最多 50MB · 裁剪后上传</span>
    </button>
    <p v-if="pendingSources.length || editorVisible" class="queue-note" role="status">正在逐张处理图片{{ pendingSources.length ? `，之后还有 ${pendingSources.length} 张` : '' }}。取消当前裁剪会跳过这张，已加入的图片会保留。</p>
    <div class="shared-fields">
      <label for="upload-publication-title">作品标题</label>
      <el-input id="upload-publication-title" v-model="title" maxlength="80" show-word-limit placeholder="为这一组图片起个名字" size="large" :disabled="operationBusy" />
      <label for="upload-publication-description">作品介绍 <span class="muted">选填</span></label>
      <el-input id="upload-publication-description" v-model="description" type="textarea" :rows="3" maxlength="2000" show-word-limit placeholder="写下这组图片的背景、感受或想分享的故事…" :disabled="operationBusy" />
      <label class="restricted-option" for="upload-publication-restricted"><input id="upload-publication-restricted" v-model="restrictedSubmission" type="checkbox" :disabled="operationBusy || anyPreviewBusy" /><span><strong>主动标记整组为限制级</strong><small>未开启时仍会根据每张图片的实际内容自动分级；切换后各张已采用的 AI 预览需要重新生成。</small></span></label>
    </div>
    <div v-if="items.length" class="upload-items" aria-label="作品图片与各自的 AI 设置">
      <article v-for="(item, index) in items" :key="item.id" class="upload-item">
        <header class="upload-item-heading"><strong>图片 {{ index + 1 }}<span v-if="index === 0"> · 封面优先</span></strong><div><el-button size="small" :disabled="operationBusy || anyPreviewBusy || index === 0" :aria-label="`将图片 ${index + 1} 前移`" @click="move(item.id, -1)">前移</el-button><el-button size="small" :disabled="operationBusy || anyPreviewBusy || index === items.length - 1" :aria-label="`将图片 ${index + 1} 后移`" @click="move(item.id, 1)">后移</el-button><el-button size="small" :disabled="operationBusy || anyPreviewBusy" :aria-label="`移除图片 ${index + 1}`" @click="remove(item.id)">移除</el-button></div></header>
        <div class="upload-image-summary"><img :src="item.url" :alt="`待上传的第 ${index + 1} 张图片`" /><div><p>{{ item.file.name }}</p><span>{{ item.size }}</span><el-button size="small" :disabled="operationBusy || anyPreviewBusy" @click="editAgain(item.id)">重新裁剪 / 压缩</el-button></div></div>
        <UploadImageSettings :ref="value => setSettingsRef(item.id, value)" v-model="item.form" :file="item.file" :restricted-submission="restrictedSubmission" :id-prefix="`upload-image-${item.id}`" :disabled="operationBusy || anyPreviewBusy" :preview-disabled="anyPreviewBusy && !item.preview.busy" @state="state => updatePreview(item.id, state)" />
      </article>
    </div>
    <p v-if="publishBlocked" class="preview-block-note">部分图片的 AI 预览尚未采用。请在对应图片中采用预览或关闭 AI 解释，也可以先保存整组草稿。</p>
    <div class="upload-tip"><span>◇</span><p>每张图片独立审核。关闭某张的 AI 解释后，作品中不会展示该张的解释板块。保存草稿不会额外调用 AI。</p></div>
    <template #footer><div class="compose-footer"><el-button :disabled="operationBusy" @click="visible = false">取消</el-button><div><el-button :loading="action === 'DRAFT'" :disabled="!canSubmit" @click="upload('DRAFT')">存入个人仓库</el-button><el-button type="primary" :loading="action === 'PUBLISH'" :disabled="!canSubmit || publishBlocked" @click="upload('PUBLISH')">发布 {{ items.length || '' }} 张灵感 ↗</el-button></div></div></template>
  </el-dialog>
  <ImageCropDialog v-model="editorVisible" :file="cropSource" @applied="applyEdited" />
</template>

<style scoped>
.batch-upload-dialog :deep(.el-dialog__body) { max-height: 68vh; overflow-y: auto; }
.batch-drop-zone { min-height: 155px; }
.batch-drop-zone .upload-symbol { font-size: 25px; }
.queue-note { margin: 12px 0 0; color: #708565; font-size: 11px; line-height: 1.8; }
.shared-fields > label:not(.restricted-option) { display: block; margin: 19px 0 9px; font-size: 13px; color: #41523e; }
.restricted-option { display: flex; align-items: flex-start; gap: 10px; margin-top: 18px; padding: 14px; background: #faf7f1; border: 1px solid #e6ddcf; border-radius: 10px; }
.restricted-option input { flex-shrink: 0; width: 17px; height: 17px; margin: 1px 0 0; accent-color: #56744e; }
.restricted-option strong { display: block; color: #41523e; font-size: 12px; }
.restricted-option small { display: block; margin-top: 6px; color: #899181; font-size: 11px; line-height: 1.7; }
.upload-items { display: grid; gap: 17px; margin-top: 22px; }
.upload-item { overflow: hidden; padding: 17px; border: 1px solid #e0e7da; border-radius: 12px; background: #fcfdf9; }
.upload-item-heading { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 14px; }
.upload-item-heading > strong { color: #405939; font-size: 13px; }
.upload-item-heading > strong > span { font-size: 10px; font-weight: 400; color: #8a9683; }
.upload-item-heading > div { display: flex; gap: 5px; }
.upload-item-heading :deep(.el-button + .el-button) { margin-left: 0; }
.upload-image-summary { display: flex; align-items: center; gap: 15px; }
.upload-image-summary > img { width: 118px; height: 100px; object-fit: contain; border-radius: 8px; background: #e9eee5; }
.upload-image-summary > div { display: grid; justify-items: start; gap: 9px; min-width: 0; }
.upload-image-summary p { max-width: 100%; margin: 0; overflow-wrap: anywhere; font-size: 12px; color: #5c6f53; }
.upload-image-summary span { font-size: 11px; color: #899181; }
.preview-block-note { color: #9a734a; font-size: 11px; line-height: 1.8; }
.compose-footer { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.compose-footer > div { display: flex; gap: 10px; }
.compose-footer :deep(.el-button + .el-button) { margin-left: 0; }
@media (max-width: 480px) { .upload-item { padding: 12px; } .upload-item-heading { flex-wrap: wrap; } .upload-image-summary { gap: 10px; } .upload-image-summary > img { width: 90px; height: 85px; } .compose-footer { flex-wrap: wrap; justify-content: flex-end; } }
</style>
