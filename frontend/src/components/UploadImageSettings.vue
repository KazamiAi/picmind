<script setup lang="ts">
import { watch } from 'vue'
import type { ImageComposeInput } from '../types'
import { useAiExplanationPreview } from '../composables/useAiExplanationPreview'
import AiExplanationPreview from './AiExplanationPreview.vue'

export interface UploadPreviewStatus { busy: boolean; publishBlocked: boolean; token: string }
const model = defineModel<ImageComposeInput>({ required: true })
const props = defineProps<{ file: File; restrictedSubmission: boolean; idPrefix: string; disabled?: boolean; previewDisabled?: boolean }>()
const emit = defineEmits<{ state: [status: UploadPreviewStatus] }>()
watch(() => props.restrictedSubmission, value => { model.value.restrictedSubmission = value }, { immediate: true, flush: 'sync' })
const aiPreview = useAiExplanationPreview(model, () => props.file)
watch(() => [aiPreview.busy, aiPreview.publishBlocked, aiPreview.token] as const, () => {
  emit('state', { busy: aiPreview.busy, publishBlocked: aiPreview.publishBlocked, token: aiPreview.token })
}, { immediate: true, flush: 'sync' })
defineExpose({ reportSubmissionError: aiPreview.reportSubmissionError })
</script>

<template>
  <div class="image-ai-options">
    <label class="image-ai-toggle" :for="`${idPrefix}-ai`"><input :id="`${idPrefix}-ai`" v-model="model.generateAiDescription" type="checkbox" :disabled="disabled" :aria-controls="`${idPrefix}-guidance-wrap`" /><span><strong>为这张图片生成 AI 解释</strong><small>{{ model.generateAiDescription ? '只使用本张的关键词与预览，不影响其他图片' : '这张只展示作品介绍，不显示 AI 解释板块' }}</small></span></label>
    <div v-if="model.generateAiDescription" :id="`${idPrefix}-guidance-wrap`" class="image-ai-guidance">
      <label :for="`${idPrefix}-guidance`">这张图片的引导关键词 <span class="muted">选填</span></label>
      <el-input :id="`${idPrefix}-guidance`" v-model="model.aiGuidance" type="textarea" :rows="2" maxlength="300" show-word-limit placeholder="例如：突出光影与构图、旅行的松弛感、用诗意的语言描述…" :disabled="disabled" />
      <AiExplanationPreview :state="aiPreview" :disabled="disabled || previewDisabled" />
    </div>
  </div>
</template>

<style scoped>
.image-ai-options { margin-top: 16px; padding-top: 15px; border-top: 1px solid #e0e7da; }
.image-ai-toggle { display: flex; align-items: flex-start; gap: 10px; cursor: pointer; }
.image-ai-toggle input { flex-shrink: 0; width: 17px; height: 17px; margin: 2px 0 0; accent-color: #56744e; }
.image-ai-toggle strong { display: block; font-size: 12px; color: #405939; }
.image-ai-toggle small { display: block; margin-top: 5px; font-size: 11px; line-height: 1.7; color: #899181; }
.image-ai-guidance { margin-top: 14px; }
.image-ai-guidance > label { display: block; margin-bottom: 8px; font-size: 12px; color: #41523e; }
</style>
