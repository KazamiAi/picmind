<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { request } from '../api'
import type { User } from '../types'

const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ updated: [user: User] }>()
const picker = ref<HTMLInputElement>()
const canvas = ref<HTMLCanvasElement>()
const file = ref<File | null>(null)
const width = ref(0), height = ref(0), zoom = ref(1), outputSize = ref(256)
const busy = ref(false), decoding = ref(false)
const centerX = ref(0), centerY = ref(0)
const error = ref('')
let source: ImageBitmap | undefined
let version = 0
let drag: { x: number; y: number; centerX: number; centerY: number } | undefined
const maxZoom = computed(() => Math.max(1, Math.min(width.value, height.value) / 64))
const cropSize = computed(() => Math.max(64, Math.floor(Math.min(width.value, height.value) / zoom.value)))
const cropX = computed(() => Math.max(0, Math.min(width.value - cropSize.value, Math.round(centerX.value - cropSize.value / 2))))
const cropY = computed(() => Math.max(0, Math.min(height.value - cropSize.value, Math.round(centerY.value - cropSize.value / 2))))

function render() {
  const context = canvas.value?.getContext('2d')
  if (!source || !context) return
  context.fillStyle = '#fff'
  context.fillRect(0, 0, 320, 320)
  context.drawImage(source, cropX.value, cropY.value, cropSize.value, cropSize.value, 0, 0, 320, 320)
}
watch([zoom, centerX, centerY], render)
async function choose(event: Event) {
  const selected = (event.target as HTMLInputElement).files?.[0]
  if (!selected) return
  error.value = ''
  if (!['image/jpeg', 'image/png'].includes(selected.type) || selected.size > 10 * 1024 * 1024) {
    error.value = '请选择 10MB 以内的 JPEG / PNG 图片'
    return
  }
  const current = ++version
  decoding.value = true
  let bitmap: ImageBitmap | undefined
  try {
    bitmap = await createImageBitmap(selected, { imageOrientation: 'from-image' })
    if (bitmap.width < 64 || bitmap.height < 64 || bitmap.width > 4096 || bitmap.height > 4096 || bitmap.width * bitmap.height > 16000000) {
      throw new Error('原图每边需为 64–4096 像素，且不超过 1600 万像素')
    }
    // Normalize EXIF orientation before uploading so the server and preview use identical crop coordinates.
    const normalized = document.createElement('canvas')
    normalized.width = bitmap.width
    normalized.height = bitmap.height
    const context = normalized.getContext('2d')!
    context.fillStyle = '#fff'
    context.fillRect(0, 0, normalized.width, normalized.height)
    context.drawImage(bitmap, 0, 0)
    const blob = await new Promise<Blob>((resolve, reject) => normalized.toBlob(value => value ? resolve(value) : reject(new Error('图片转换失败')), 'image/jpeg', .94))
    if (blob.size > 10 * 1024 * 1024) throw new Error('处理后的原图超过 10MB，请缩小图片')
    if (current !== version) { bitmap.close(); return }
    source?.close()
    source = bitmap
    file.value = new File([blob], 'avatar-source.jpg', { type: 'image/jpeg' })
    width.value = bitmap.width
    height.value = bitmap.height
    centerX.value = bitmap.width / 2
    centerY.value = bitmap.height / 2
    zoom.value = 1
    await nextTick()
    render()
  } catch (issue) {
    bitmap?.close()
    if (current === version) error.value = issue instanceof Error ? issue.message : '图片无法打开'
  } finally { if (current === version) decoding.value = false }
}
function down(event: PointerEvent) {
  if (!file.value || busy.value) return
  canvas.value?.setPointerCapture(event.pointerId)
  drag = { x: event.clientX, y: event.clientY, centerX: centerX.value, centerY: centerY.value }
}
function move(event: PointerEvent) {
  if (!drag || !canvas.value) return
  const ratio = cropSize.value / canvas.value.getBoundingClientRect().width
  const half = cropSize.value / 2
  centerX.value = Math.max(half, Math.min(width.value - half, drag.centerX - (event.clientX - drag.x) * ratio))
  centerY.value = Math.max(half, Math.min(height.value - half, drag.centerY - (event.clientY - drag.y) * ratio))
}
async function save() {
  if (!file.value || busy.value) return
  busy.value = true
  const data = new FormData()
  data.append('file', file.value)
  data.append('x', String(cropX.value)); data.append('y', String(cropY.value))
  data.append('cropSize', String(cropSize.value)); data.append('outputSize', String(outputSize.value))
  try {
    const user = await request<User>({ url: '/users/me/avatar', method: 'POST', data, timeout: 60000 })
    emit('updated', user)
    visible.value = false
    ElMessage.success('头像已更新')
  } catch { /* Preserve the crop for correction or retry. */ }
  finally { busy.value = false }
}
function clear() {
  version++
  source?.close(); source = undefined
  file.value = null; width.value = 0; height.value = 0; error.value = ''; decoding.value = false; drag = undefined
  if (picker.value) picker.value.value = ''
}
onUnmounted(clear)
</script>

<template>
  <el-dialog v-model="visible" title="选择并裁剪头像" width="min(560px, 94vw)" :show-close="!busy" :close-on-click-modal="!busy" :close-on-press-escape="!busy" @closed="clear">
    <p class="muted">拖动图片调整位置，缩放选择范围。原图 64–4096 像素，最大 10MB。</p>
    <input ref="picker" class="visually-hidden" type="file" accept="image/jpeg,image/png" aria-label="选择头像原图" :disabled="busy || decoding" @change="choose" />
    <el-button :loading="decoding" :disabled="busy" @click="picker?.click()">{{ file ? '更换原图' : '选择原图' }}</el-button>
    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <div v-show="file" class="avatar-editor">
      <div class="crop-stage"><canvas ref="canvas" width="320" height="320" aria-label="头像裁剪预览，拖动调整位置" @pointerdown="down" @pointermove="move" @pointerup="drag = undefined" @pointercancel="drag = undefined" /><div class="crop-round-mask"></div></div>
      <p class="muted crop-source">原图 {{ width }} × {{ height }} · 当前裁剪 {{ cropSize }} × {{ cropSize }}</p>
      <label for="avatar-zoom">缩放</label><input id="avatar-zoom" v-model.number="zoom" type="range" min="1" :max="maxZoom" step="0.05" :disabled="busy" />
      <div class="crop-position"><label>X 位置<input v-model.number="centerX" type="range" :min="cropSize / 2" :max="width - cropSize / 2" step="1" :disabled="busy" /></label><label>Y 位置<input v-model.number="centerY" type="range" :min="cropSize / 2" :max="height - cropSize / 2" step="1" :disabled="busy" /></label></div>
      <label for="avatar-output">导出大小</label><select id="avatar-output" v-model.number="outputSize" class="native-select" :disabled="busy"><option v-for="size in [128, 256, 512, 1024]" :key="size" :value="size">{{ size }} × {{ size }} 像素</option></select>
    </div>
    <template #footer><el-button :disabled="busy" @click="visible = false">取消</el-button><el-button type="primary" :disabled="!file || decoding" :loading="busy" @click="save">保存头像</el-button></template>
  </el-dialog>
</template>
