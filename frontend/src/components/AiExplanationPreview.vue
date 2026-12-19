<script setup lang="ts">
import { computed } from 'vue'
import type { AiPreviewState } from '../composables/useAiExplanationPreview'
import { getAiProviderLabel } from '../ai'
import { useContentPreferencesStore } from '../stores/contentPreferences'
import SharedReviewFeedbackPanel from './SharedReviewFeedbackPanel.vue'

const props = defineProps<{ state: AiPreviewState; disabled?: boolean }>()
const preferences = useContentPreferencesStore()
const restrictedHidden = computed(() => props.state.candidate?.contentRating === 'RESTRICTED' && (!preferences.ready || !preferences.showRestricted))
</script>

<template>
  <section class="ai-preview" aria-label="AI 解释预览" aria-live="polite" :aria-busy="state.busy">
    <div class="preview-heading"><strong>先看看 AI 会怎么写</strong><span>确认喜欢后，再采用这版解释</span></div>
    <el-button :loading="state.busy" :disabled="disabled || !state.ready || state.busy" @click="state.generate">{{ state.candidate ? '重新生成预览' : '生成解释预览' }}</el-button>
    <p v-if="!state.ready" class="preview-note">先选择一张图片，即可预览关键词带来的解释效果。</p>
    <p v-else-if="state.busy" class="preview-note">正在理解图片与关键词，请稍候。你可以调整关键词，重新生成。</p>
    <p v-else-if="!state.candidate && !state.error" class="preview-note">预览后可决定是否采用，也可以直接发布，等待 AI 自动生成解释。</p>
    <div v-if="state.error" class="preview-error" role="alert">{{ state.error }}</div>
    <div v-if="state.candidate" :class="['preview-result', { adopted: state.adopted }]">
      <template v-if="state.candidate.safe && restrictedHidden"><p class="preview-note">此预览属于限制级，开启限制级开关后可查看和采用；也可先保存草稿。</p><p v-if="state.adopted" class="preview-note">已采用的解释仍会保留，无需重新生成。</p></template>
      <template v-else-if="state.candidate.safe">
        <div class="preview-result-heading"><span>{{ state.adopted ? '✓ 已采用这版解释' : 'AI 解释预览 · 待选择' }}</span><small v-if="state.candidate.aiProvider">{{ getAiProviderLabel(state.candidate.aiProvider) }}</small></div>
        <p v-if="state.candidate.contentRating === 'RESTRICTED'" class="preview-note"><span class="restricted-badge">限制级 · 18+</span> 发布后仅向开启限制级展示的用户显示。</p>
        <p class="preview-description">{{ state.candidate.aiDescription }}</p>
        <div v-if="state.candidate.aiTags.length" class="preview-tags"><span v-for="tag in state.candidate.aiTags" :key="tag"># {{ tag }}</span></div>
        <p class="preview-note">{{ state.adopted ? '发布后将展示这版内容；修改关键词或图片后，需要重新预览并采用。' : '这是一份候选解释。选择采用后发布，展示的会是这里的内容。' }}</p>
        <el-button v-if="!state.adopted" type="primary" :disabled="disabled || state.expired || state.busy" @click="state.adopt">采用这版解释</el-button>
      </template>
      <template v-else><strong class="preview-rejected">{{ state.candidate.reviewRequired ? '图片需要进一步复核' : '这张图片暂时无法生成可用解释' }}</strong><SharedReviewFeedbackPanel :feedback="state.candidate.reviewFeedback" :reason="state.candidate.reason" :review-required="state.candidate.reviewRequired" /><p class="preview-note">{{ state.candidate.reviewRequired ? '可先保存草稿，或不采用 AI 解释后提交发布，等待管理员复核。' : '可调整上方图片或引导关键词后重新预览；标题与图片介绍也可以继续修改。' }}</p></template>
    </div>
    <div v-if="state.candidate || state.error" class="preview-decision"><el-button text :disabled="disabled" @click="state.decline">不使用 AI 解释</el-button><span v-if="state.publishBlocked">{{ state.candidate?.safe === false ? '请修改图片或关键词后重新预览，仍可先保存草稿。' : '发布前请采用一版解释，或选择不使用 AI 解释。仍可保存草稿。' }}</span></div>
  </section>
</template>

<style scoped>
.ai-preview { margin-top: 17px; padding-top: 15px; border-top: 1px solid #dfe7d9; }
.preview-heading { display: grid; gap: 5px; margin-bottom: 12px; }
.preview-heading strong { font-size: 12px; color: #405939; font-weight: 600; }
.preview-heading > span, .preview-note { color: #7b8876; font-size: 11px; line-height: 1.8; }
.preview-note { margin: 9px 0 0; }
.preview-result { margin-top: 13px; padding: 14px; border: 1px solid #dfe5da; border-radius: 8px; background: #fff; }
.preview-result.adopted { border-color: #9db590; background: #fcfff8; }
.preview-result-heading { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 5px; color: #517447; font-size: 12px; font-weight: 600; }
.preview-result-heading small { color: #8a9781; font-size: 10px; font-weight: 400; }
.preview-description { margin: 12px 0; color: #4d5d48; font-size: 12px; line-height: 1.9; white-space: pre-wrap; overflow-wrap: anywhere; }
.preview-tags { display: flex; flex-wrap: wrap; gap: 6px 12px; color: #6c835e; font-size: 10px; }
.preview-result :deep(.el-button) { margin-top: 12px; }
.preview-error { margin-top: 12px; padding: 10px 12px; background: #fff6ee; border-radius: 6px; color: #9a643c; font-size: 11px; line-height: 1.8; }
.preview-rejected { color: #a16447; font-size: 12px; }
.preview-decision { display: flex; flex-wrap: wrap; align-items: center; gap: 5px 10px; margin-top: 10px; }
.preview-decision :deep(.el-button) { padding-left: 0; }
.preview-decision > span { color: #8b7c63; font-size: 10px; line-height: 1.7; }
</style>
