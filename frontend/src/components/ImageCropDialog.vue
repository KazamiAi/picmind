<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, shallowRef, watch } from 'vue'
import { exportEditedImage, fitCrop, openEditableImage, type EditableImage, type EditedImage } from '../imageEditing'

const visible = defineModel<boolean>({ required: true })
const props = defineProps<{ file: File | null }>()
const emit = defineEmits<{ applied: [image: EditedImage] }>()
const image = shallowRef<EditableImage | null>(null)
const canvas = ref<HTMLCanvasElement>()
const decoding = ref(false)
const exporting = ref(false)
const error = ref('')
const ratio = ref('original')
const zoom = ref(1)
const centerX = ref(0)
const centerY = ref(0)
const maxEdge = ref(2560)
const format = ref<'image/jpeg' | 'image/png'>('image/jpeg')
const ratios = [
  { value: 'original', label: '原图比例' }, { value: '1', label: '1 : 1' },
  { value: String(4 / 3), label: '4 : 3' }, { value: String(3 / 4), label: '3 : 4' },
  { value: String(16 / 9), label: '16 : 9' },
]
const busy = computed(() => decoding.value || exporting.value)
function ratioAvailable(value: string) {
  if (!image.value) return false
  try {
    fitCrop(image.value.width, image.value.height, value === 'original' ? null : Number(value), 1, centerX.value, centerY.value)
    return true
  } catch { return false }
}
const maxZoom = computed(() => {
  if (!image.value || !ratioAvailable(ratio.value)) return 1
  const base = fitCrop(image.value.width, image.value.height, ratio.value === 'original' ? null : Number(ratio.value), 1, centerX.value, centerY.value)
  return Math.max(1, Math.min(8, base.width, base.height))
})
watch(maxZoom, maximum => { zoom.value = Math.min(zoom.value, maximum) })
const crop = computed(() => image.value ? fitCrop(image.value.width, image.value.height,
  ratio.value === 'original' ? null : Number(ratio.value), zoom.value, centerX.value, centerY.value) : null)
const expectedSize = computed(() => {
  if (!crop.value) return ''
  const scale = Math.min(1, maxEdge.value / Math.max(crop.value.width, crop.value.height),
    Math.sqrt(10_000_000 / (crop.value.width * crop.value.height)))
  return `${Math.max(1, Math.floor(crop.value.width * scale))} × ${Math.max(1, Math.floor(crop.value.height * scale))}`
})
let generation = 0
let drag: { id: number; x: number; y: number; centerX: number; centerY: number } | null = null

function dispose() {
  generation++
  image.value?.close()
  image.value = null
  drag = null
  decoding.value = false
  exporting.value = false
}
function reset() {
  ratio.value = 'original'
  zoom.value = 1
  centerX.value = (image.value?.width ?? 0) / 2
  centerY.value = (image.value?.height ?? 0) / 2
}
watch([() => visible.value, () => props.file], async ([open, file]) => {
  dispose()
  error.value = ''
  if (!open || !file) return
  const run = generation
  decoding.value = true
  try {
    const decoded = await openEditableImage(file)
    if (run !== generation || !visible.value) { decoded.close(); return }
    image.value = decoded
    format.value = decoded.mimeType
    maxEdge.value = 2560
    reset()
  } catch (cause) {
    if (run === generation) error.value = cause instanceof Error ? cause.message : '图片无法打开，请选择其他 JPEG 或 PNG 图片。'
  } finally {
    if (run === generation) { decoding.value = false; await nextTick(); draw() }
  }
}, { immediate: true, flush: 'sync' })

function draw() {
  const target = canvas.value
  const source = image.value
  const selection = crop.value
  if (!target || !source || !selection || !visible.value) return
  const context = target.getContext('2d')
  if (!context) return
  const scale = Math.min(target.width / source.width, target.height / source.height)
  const offsetX = (target.width - source.width * scale) / 2
  const offsetY = (target.height - source.height * scale) / 2
  context.clearRect(0, 0, target.width, target.height)
  context.fillStyle = '#e7ece4'
  context.fillRect(0, 0, target.width, target.height)
  context.drawImage(source.source, offsetX, offsetY, source.width * scale, source.height * scale)
  const x = offsetX + selection.x * scale
  const y = offsetY + selection.y * scale
  const width = selection.width * scale
  const height = selection.height * scale
  context.fillStyle = '#10251db3'
  context.fillRect(0, 0, target.width, y)
  context.fillRect(0, y + height, target.width, target.height - y - height)
  context.fillRect(0, y, x, height)
  context.fillRect(x + width, y, target.width - x - width, height)
  context.strokeStyle = '#ffffff'
  context.lineWidth = 2
  context.strokeRect(x, y, width, height)
  context.lineWidth = 1
  context.strokeStyle = '#ffffff80'
  for (const fraction of [1 / 3, 2 / 3]) {
    context.beginPath()
    context.moveTo(x + width * fraction, y)
    context.lineTo(x + width * fraction, y + height)
    context.moveTo(x, y + height * fraction)
    context.lineTo(x + width, y + height * fraction)
    context.stroke()
  }
}
watch([crop, canvas], () => { void nextTick(draw) })
function recenter(x: number, y: number) {
  if (!image.value || !crop.value) return
  centerX.value = Math.max(crop.value.width / 2, Math.min(image.value.width - crop.value.width / 2, x))
  centerY.value = Math.max(crop.value.height / 2, Math.min(image.value.height - crop.value.height / 2, y))
}
function startDrag(event: PointerEvent) {
  if (busy.value || !image.value || !crop.value) return
  event.preventDefault()
  const target = event.currentTarget as HTMLCanvasElement
  target.setPointerCapture(event.pointerId)
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY,
    centerX: crop.value.x + crop.value.width / 2, centerY: crop.value.y + crop.value.height / 2 }
}
function moveDrag(event: PointerEvent) {
  if (!drag || drag.id !== event.pointerId || !image.value || !canvas.value || busy.value) return
  const bounds = canvas.value.getBoundingClientRect()
  if (!bounds.width || !bounds.height) return
  const scale = Math.min(canvas.value.width / image.value.width, canvas.value.height / image.value.height)
  recenter(drag.centerX + (event.clientX - drag.x) * canvas.value.width / bounds.width / scale,
    drag.centerY + (event.clientY - drag.y) * canvas.value.height / bounds.height / scale)
}
function stopDrag(event: PointerEvent) { if (drag?.id === event.pointerId) drag = null }
function nudge(x: number, y: number) {
  if (busy.value || !crop.value || !image.value) return
  const step = Math.max(1, Math.min(image.value.width, image.value.height) / 100)
  recenter(crop.value.x + crop.value.width / 2 + x * step, crop.value.y + crop.value.height / 2 + y * step)
}
async function apply(wholeImage = false) {
  if (!image.value || !crop.value || busy.value) return
  const run = generation
  exporting.value = true
  error.value = ''
  try {
    const selection = wholeImage ? { x: 0, y: 0, width: image.value.width, height: image.value.height } : crop.value
    const result = await exportEditedImage(image.value, selection, { maxEdge: maxEdge.value, format: format.value })
    if (run !== generation || !visible.value) return
    const stem = props.file?.name.replace(/\.[^.]+$/, '').slice(0, 120) || '图片'
    result.file = new File([result.file], `${stem}.${result.file.type === 'image/png' ? 'png' : 'jpg'}`, { type: result.file.type })
    emit('applied', result)
    visible.value = false
  } catch (cause) {
    if (run === generation) error.value = cause instanceof Error ? cause.message : '图片处理失败，请缩小裁剪范围后重试。'
  } finally { if (run === generation) exporting.value = false }
}
onUnmounted(dispose)
</script>

<template>
  <el-dialog v-model="visible" title="裁剪与压缩图片" width="min(760px, 96vw)" append-to-body :close-on-click-modal="!exporting" :close-on-press-escape="!exporting" :show-close="!exporting">
    <p class="editor-intro">拖动选择区域、调整比例，也可以保留整图。大照片会在本地缩小后上传。</p>
    <p v-if="decoding" class="editor-loading" role="status">正在打开图片…</p>
    <div v-if="image" class="image-editor">
      <canvas ref="canvas" width="720" height="480" class="image-crop-canvas" tabindex="0" aria-label="拖动调整裁剪位置，也可使用方向键移动" @pointerdown="startDrag" @pointermove="moveDrag" @pointerup="stopDrag" @pointercancel="stopDrag" @lostpointercapture="stopDrag" @keydown.left.prevent="nudge(-1, 0)" @keydown.right.prevent="nudge(1, 0)" @keydown.up.prevent="nudge(0, -1)" @keydown.down.prevent="nudge(0, 1)" />
      <div class="crop-ratios" role="group" aria-label="裁剪比例"><button v-for="option in ratios" :key="option.value" type="button" :class="{ selected: ratio === option.value }" :aria-pressed="ratio === option.value" :disabled="exporting || !ratioAvailable(option.value)" @click="ratio = option.value">{{ option.label }}</button><button type="button" class="crop-reset" :disabled="exporting" @click="reset">重置裁剪</button></div>
      <label class="editor-zoom">裁剪范围 <input v-model.number="zoom" type="range" min="1" :max="maxZoom" step="0.05" :disabled="exporting || maxZoom === 1" /><span>{{ zoom.toFixed(1) }}×</span></label>
      <div class="editor-settings"><label>输出长边<select v-model.number="maxEdge" :disabled="exporting"><option v-for="edge in [1280, 1920, 2560, 4096]" :key="edge" :value="edge">最多 {{ edge }} 像素</option></select></label><label>图片格式<select v-model="format" :disabled="exporting"><option value="image/jpeg">JPEG · 适合照片</option><option value="image/png">PNG · 保留透明</option></select></label></div>
      <p class="editor-summary">当前图片 {{ image.width }} × {{ image.height }} · 目标尺寸 {{ expectedSize }} 像素</p>
      <p class="editor-note">自动控制图片体积，必要时进一步缩小尺寸。{{ format === 'image/jpeg' ? 'JPEG 会将透明区域转为白色。' : 'PNG 保留透明区域。' }}取消不会替换已选择的图片。</p>
    </div>
    <p v-if="error" class="editor-error" role="alert">{{ error }}</p>
    <template #footer><div class="editor-footer"><el-button :disabled="exporting" @click="visible = false">取消</el-button><div><el-button :disabled="busy || !image" @click="apply(true)">使用整图并压缩</el-button><el-button type="primary" :disabled="busy || !image" :loading="exporting" @click="apply(false)">应用裁剪</el-button></div></div></template>
  </el-dialog>
</template>

<style scoped>
.editor-intro { margin: 0 0 15px; color: #7b8876; font-size: 12px; line-height: 1.8; }
.editor-loading { display: grid; place-items: center; min-height: 180px; color: #70816b; font-size: 13px; }
.image-crop-canvas { display: block; width: 100%; aspect-ratio: 3 / 2; border-radius: 11px; background: #e7ece4; cursor: move; touch-action: none; }
.image-crop-canvas:focus-visible { outline: 3px solid #84b3a5; outline-offset: 3px; }
.crop-ratios { display: flex; flex-wrap: wrap; gap: 7px; margin-top: 15px; }
.crop-ratios button { border: 1px solid #dce5d6; border-radius: 7px; background: #fff; padding: 7px 11px; color: #75856d; font-size: 11px; }
.crop-ratios button.selected { background: #176b5a; border-color: #176b5a; color: #fff; }
.crop-ratios .crop-reset { margin-left: auto; border-color: transparent; background: transparent; }
.editor-zoom { display: flex; align-items: center; gap: 14px; margin: 18px 0; font-size: 12px; }
.editor-zoom input { flex: 1; min-width: 0; accent-color: #176b5a; }
.editor-zoom > span { width: 36px; text-align: right; color: #7f8f75; font-size: 11px; }
.editor-settings { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.editor-settings label { margin: 0; font-size: 11px; color: #75856c; }
.editor-settings select { display: block; width: 100%; margin-top: 7px; border: 1px solid #dde5d7; border-radius: 8px; background: white; padding: 10px; color: #425b3d; font: inherit; font-size: 12px; }
.editor-summary { margin: 14px 0 0; color: #63835a; font-size: 11px; }
.editor-note { margin: 8px 0 0; color: #929b88; font-size: 10px; line-height: 1.8; }
.editor-error { padding: 12px; border-radius: 8px; background: #fff5ed; color: #a16447; font-size: 12px; line-height: 1.7; }
.editor-footer { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.editor-footer > div { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }
.editor-footer :deep(.el-button + .el-button) { margin-left: 0; }
@media (max-width: 480px) { .crop-ratios { gap: 5px; } .crop-ratios button { padding: 7px 8px; font-size: 10px; } .editor-settings { gap: 9px; } .editor-footer { align-items: flex-end; } .editor-footer :deep(.el-button) { padding-inline: 10px; font-size: 11px; } }
</style>
