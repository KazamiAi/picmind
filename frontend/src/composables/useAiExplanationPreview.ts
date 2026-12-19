import { computed, onUnmounted, reactive, ref, watch, type Ref } from 'vue'
import { request } from '../api'
import type { AiExplanationPreview, ImageComposeInput, ImageInfo } from '../types'

export function useAiExplanationPreview(input: Ref<ImageComposeInput>, source: () => File | number | null) {
  const candidate = ref<AiExplanationPreview | null>(null)
  const busy = ref(false)
  const adopted = ref(false)
  const expired = ref(false)
  const error = ref('')
  const needsDecision = ref(false)
  const hasSession = ref(false)
  let generation = 0
  let controller: AbortController | undefined
  let expirationTimer: ReturnType<typeof setTimeout> | undefined

  function clear() {
    generation++
    controller?.abort()
    controller = undefined
    clearTimeout(expirationTimer)
    candidate.value = null
    busy.value = false
    adopted.value = false
    expired.value = false
    error.value = ''
    needsDecision.value = false
    hasSession.value = false
  }

  watch([source, () => input.value.aiGuidance.trim(), () => input.value.generateAiDescription, () => input.value.restrictedSubmission], (current, previous) => {
    clear()
    // A local choice must survive background refreshes, even if the user later restores the old keywords.
    if (current[0] && current[0] === previous[0]) hasSession.value = true
  }, { flush: 'sync' })

  function expire() {
    expired.value = true
    adopted.value = false
    needsDecision.value = true
    error.value = '这版预览已过期，内容仍保留在这里。请重新生成预览，再选择采用。'
  }

  function isExpired() {
    const deadline = candidate.value?.expiresAt
    return !!deadline && Date.parse(deadline) <= Date.now()
  }

  async function generate() {
    const currentSource = source()
    if (!currentSource || !input.value.generateAiDescription || busy.value) return
    clear()
    const run = ++generation
    const abort = new AbortController()
    controller = abort
    busy.value = true
    needsDecision.value = true
    hasSession.value = true
    const guidance = input.value.aiGuidance.trim()
    const restrictedSubmission = input.value.restrictedSubmission
    try {
      let data: FormData | { aiGuidance: string; restrictedSubmission: boolean }
      const existing = typeof currentSource === 'number'
      if (existing) data = { aiGuidance: guidance, restrictedSubmission }
      else {
        data = new FormData()
        data.append('file', currentSource)
        data.append('aiGuidance', guidance)
        data.append('restrictedSubmission', String(restrictedSubmission))
      }
      const result = await request<AiExplanationPreview>({
        url: existing ? `/images/${currentSource}/ai-preview` : '/images/ai-preview',
        method: 'POST', data, timeout: 150000, signal: abort.signal, quiet: true
      })
      if (run !== generation || abort.signal.aborted) return
      candidate.value = result
      if (result.safe && result.expiresAt) {
        const remaining = Date.parse(result.expiresAt) - Date.now()
        if (remaining <= 0) expire()
        else if (Number.isFinite(remaining)) expirationTimer = setTimeout(expire, remaining)
      }
    } catch (cause: any) {
      if (run !== generation || abort.signal.aborted) return
      error.value = cause.response?.data?.message || '暂时没有生成预览，请稍后重试。填写内容已保留。'
    } finally {
      if (run === generation) { busy.value = false; controller = undefined }
    }
  }

  function adopt() {
    if (!candidate.value?.safe || busy.value) return
    if (isExpired()) { expire(); return }
    adopted.value = true
    error.value = ''
  }

  function hydrate(image: ImageInfo) {
    clear()
    if (!image.aiPreviewAdopted || !image.generateAiDescription) return
    candidate.value = {
      token: '', safe: true, contentRating: image.contentRating, reviewRequired: false, aiDescription: image.aiDescription, aiTags: image.aiTags,
      aiProvider: image.aiProvider, reason: '', expiresAt: ''
    }
    adopted.value = true
    needsDecision.value = true
  }

  function reportSubmissionError(cause: any) {
    const message = cause.response?.data?.message || cause.message || ''
    if (adopted.value && candidate.value?.token && /预览/.test(message)) expire()
  }

  onUnmounted(clear)
  return reactive({
    candidate, busy, adopted, expired, error, hasSession,
    ready: computed(() => !!source()),
    publishBlocked: computed(() => input.value.generateAiDescription && (busy.value || (needsDecision.value && !adopted.value))),
    token: computed(() => adopted.value && !expired.value ? candidate.value?.token || '' : ''),
    generate, adopt, clear, hydrate, reportSubmissionError,
    decline: () => { input.value.generateAiDescription = false }
  })
}

export type AiPreviewState = ReturnType<typeof useAiExplanationPreview>
