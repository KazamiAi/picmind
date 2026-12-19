<script setup lang="ts">
import type { ReviewFeedback } from '../types'

defineProps<{ feedback?: ReviewFeedback | null; reason?: string; previous?: boolean; heading?: string; serviceFailure?: boolean; reviewRequired?: boolean }>()

const targetLabels: Record<string, string> = {
  image: '图片内容', title: '图片标题', description: '图片介绍', guidance: '引导关键词',
  generated: 'AI 生成文字', aiGuidance: '引导关键词', aiDescription: 'AI 生成文字',
  content: '提交内容', unknown: '提交内容',
}
const categoryLabels: Record<string, string> = {
  sexual: '色情或裸露内容', violence: '暴力或血腥内容', illegal: '违法内容',
  hate: '仇恨或歧视内容', self_harm: '自伤相关内容', privacy: '隐私信息',
  prohibited: '不适宜内容', sensitive: '敏感内容', unsafe: '内容安全',
  provider_filter: '服务方安全拦截', unavailable: '审核服务异常', unknown: '审核问题', uncertainty: '待确认事项',
}
function label(value: string, labels: Record<string, string>) { return labels[value] || value }
</script>

<template>
  <section class="review-feedback" :class="{ previous }" :aria-label="previous ? '上次审核反馈' : '审核反馈'" role="status">
    <div class="review-feedback-heading"><strong>{{ previous ? serviceFailure ? '上次处理情况 · 修改参考' : '上次审核反馈 · 修改参考' : heading || (reviewRequired ? '待复核 · 暂未公开' : '审核未通过') }}</strong><span>{{ serviceFailure ? '处理尚未完成，不代表内容被判定违规' : reviewRequired ? '现有信息需要进一步确认，不代表已确认违规' : previous ? '重新提交后将按修改后的内容再次审核' : '请参考原因修改后重新提交' }}</span></div>
    <p class="review-summary">{{ feedback?.summary || reason || (reviewRequired ? '现有证据不足，需要进一步复核，图片暂不公开。' : '本次内容未通过审核，审核服务未提供具体命中项。') }}</p>
    <p v-if="serviceFailure" class="review-detail-note">可以稍后直接重试；如需调整内容，也可修改后重新提交审核。</p>
    <template v-else-if="feedback?.detailsAvailable === false || !feedback"><p class="review-detail-note">{{ feedback?.source === 'provider' ? '审核服务未提供具体命中项，暂时无法确定是哪一部分内容触发。' : '这次审核未返回更具体的命中项，以下信息以已有反馈为准。' }}</p><p class="review-detail-note">{{ reviewRequired ? '可以等待管理员复核，也可以调整内容后重新提交；图片会保持私密。' : '可更换图片，并检查标题、图片介绍和引导关键词；重新提交后会再次审核。' }}</p></template>
    <ol v-if="feedback?.issues?.length" class="review-issue-list">
      <li v-for="(issue, index) in feedback.issues" :key="index">
        <div class="review-issue-labels"><span>{{ label(issue.target, targetLabels) || '提交内容' }}</span><span v-if="issue.category">{{ label(issue.category, categoryLabels) }}</span></div>
        <p v-if="issue.reason"><strong>原因</strong>{{ issue.reason }}</p>
        <p v-if="issue.location"><strong>涉及位置</strong>{{ issue.location }}</p>
        <p v-if="issue.suggestion"><strong>修改建议</strong>{{ issue.suggestion }}</p>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.review-feedback { margin: 17px 0; padding: 16px; background: #fff7f0; border: 1px solid #ecd8c7; border-radius: 9px; color: #825d43; }
.review-feedback.previous { background: #fbf9f1; border-color: #e7e0cb; }
.review-feedback-heading { display: grid; gap: 6px; }
.review-feedback-heading strong { font-size: 13px; font-weight: 600; }
.review-feedback-heading > span, .review-detail-note { color: #99816c; font-size: 11px; line-height: 1.8; }
.review-summary { margin: 12px 0 0; font-size: 12px; line-height: 1.9; white-space: pre-wrap; overflow-wrap: anywhere; }
.review-detail-note { margin: 7px 0 0; }
.review-issue-list { display: grid; gap: 12px; list-style: none; margin: 14px 0 0; padding: 0; }
.review-issue-list li { padding: 12px; border-radius: 6px; background: #ffffffa8; }
.review-issue-labels { display: flex; flex-wrap: wrap; gap: 5px 8px; margin-bottom: 8px; }
.review-issue-labels span { padding: 3px 6px; background: #f5eadd; border-radius: 4px; color: #8a654a; font-size: 10px; }
.review-issue-list p { margin: 5px 0 0; font-size: 11px; line-height: 1.9; white-space: pre-wrap; overflow-wrap: anywhere; }
.review-issue-list p strong { display: block; color: #8b735c; font-size: 10px; font-weight: 500; }
</style>
