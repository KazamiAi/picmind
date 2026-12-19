<script setup lang="ts">
import type { ImageComposeInput } from '../types'

const model = defineModel<ImageComposeInput>({ required: true })
defineProps<{ idPrefix: string; disabled?: boolean }>()
</script>

<template>
  <div class="compose-fields">
    <label :for="`${idPrefix}-title`">图片标题</label>
    <el-input :id="`${idPrefix}-title`" v-model="model.title" maxlength="80" show-word-limit placeholder="例如：山间的一次日落" size="large" :disabled="disabled" />
    <label :for="`${idPrefix}-description`">图片介绍 <span class="muted">选填</span></label>
    <el-input :id="`${idPrefix}-description`" v-model="model.description" type="textarea" :rows="4" maxlength="2000" show-word-limit placeholder="写下拍摄背景、你的感受或想分享的故事…" :disabled="disabled" />
    <div class="compose-submission-mode">
      <label class="compose-toggle" :for="`${idPrefix}-restricted`">
        <input :id="`${idPrefix}-restricted`" v-model="model.restrictedSubmission" type="checkbox" :disabled="disabled" />
        <span><strong>主动标记为限制级</strong><small>{{ model.restrictedSubmission ? '审核通过后始终归为限制级，仅向开启展示的用户显示。' : '根据图片实际内容自动分级，符合发布规则即可通过。' }}</small></span>
      </label>
      <p class="compose-hint">未主动标记时，AI 也会自动识别适合的分级，符合规则的限制级内容无需因发布选项再转人工。浏览范围由“显示限制级内容”开关控制；切换发布选项后需重新预览。</p>
    </div>
    <div class="compose-ai-options">
      <label class="compose-toggle" :for="`${idPrefix}-ai`">
        <input :id="`${idPrefix}-ai`" v-model="model.generateAiDescription" type="checkbox" :disabled="disabled" :aria-controls="`${idPrefix}-guidance-wrap`" />
        <span><strong>生成 AI 解释</strong><small>{{ model.generateAiDescription ? '可以先预览并采用，再与你的图片介绍分别展示' : '仅展示你的图片介绍，不生成 AI 解释' }}</small></span>
      </label>
      <div v-if="model.generateAiDescription" :id="`${idPrefix}-guidance-wrap`" class="compose-guidance">
        <label :for="`${idPrefix}-guidance`">引导关键词 <span class="muted">选填</span></label>
        <el-input :id="`${idPrefix}-guidance`" v-model="model.aiGuidance" type="textarea" :rows="2" maxlength="300" show-word-limit placeholder="例如：光影与构图、旅行的松弛感、用诗意的语言描述…" :disabled="disabled" />
        <p class="compose-hint">关键词会引导表达角度；AI 仍会依据图片中的实际内容解释。</p>
        <slot name="ai-preview" />
      </div>
    </div>
    <p class="compose-review-note">普通人物、动漫画风和日常亲密接触不会仅因年龄未知而送审。关闭 AI 解释后仍进行内容审核；明确违规或关键安全事实无法确认的内容不会自动公开。</p>
  </div>
</template>

<style scoped>
.compose-fields > label { display: block; margin: 19px 0 9px; font-size: 13px; color: #41523e; }
.compose-ai-options { margin-top: 22px; padding: 16px; border: 1px solid #e0e7da; border-radius: 10px; background: #f7f9f3; }
.compose-submission-mode { margin-top: 21px; padding: 15px 16px; border: 1px solid #e6ddcf; border-radius: 10px; background: #faf7f1; }
.compose-toggle { display: flex; align-items: flex-start; gap: 10px; cursor: pointer; }
.compose-toggle input { width: 17px; height: 17px; margin: 3px 0 0; accent-color: #56744e; flex-shrink: 0; }
.compose-toggle strong { display: block; font-size: 13px; font-weight: 600; color: #354b32; }
.compose-toggle small { display: block; margin-top: 5px; color: #7b8876; font-size: 11px; line-height: 1.6; }
.compose-guidance { margin-top: 15px; }
.compose-guidance > label { display: block; margin-bottom: 8px; font-size: 12px; color: #41523e; }
.compose-hint, .compose-review-note { font-size: 11px; line-height: 1.8; color: #899181; }
.compose-hint { margin: 8px 0 0; }
.compose-review-note { margin: 13px 0 0; }
</style>
