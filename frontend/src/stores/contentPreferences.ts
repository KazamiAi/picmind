import { defineStore } from 'pinia'
import { ref } from 'vue'
import { request } from '../api'
import type { ImageInfo } from '../types'

interface ContentPreferences { showRestricted: boolean }

export const useContentPreferencesStore = defineStore('contentPreferences', () => {
  const showRestricted = ref(false)
  const ready = ref(false)
  const loading = ref(false)
  const saving = ref(false)
  const failed = ref(false)
  const revision = ref(0)
  let sessionId: number | null = null
  let sessionGeneration = 0
  let readGeneration = 0
  let readController: AbortController | undefined
  let writeController: AbortController | undefined

  function conceal() {
    // Invalidate rendered content before the server preference is read or changed.
    showRestricted.value = false
    ready.value = false
    revision.value++
  }

  async function refresh() {
    if (sessionId === null || saving.value) return
    const session = sessionGeneration
    const run = ++readGeneration
    readController?.abort()
    const abort = new AbortController()
    readController = abort
    conceal()
    loading.value = true
    failed.value = false
    try {
      const result = await request<ContentPreferences>({ url: '/users/me/content-preferences', quiet: true, signal: abort.signal })
      if (run !== readGeneration || session !== sessionGeneration || abort.signal.aborted) return
      showRestricted.value = result.showRestricted === true
      ready.value = true
    } catch {
      if (run === readGeneration && session === sessionGeneration && !abort.signal.aborted) failed.value = true
    } finally {
      if (run === readGeneration && session === sessionGeneration) { loading.value = false; readController = undefined }
    }
  }

  function bindSession(userId: number | null) {
    sessionGeneration++
    readGeneration++
    readController?.abort()
    writeController?.abort()
    readController = undefined
    writeController = undefined
    sessionId = userId
    conceal()
    loading.value = false
    saving.value = false
    failed.value = false
    if (userId !== null) void refresh()
  }

  async function update(enabled: boolean, adultConfirmed: boolean) {
    if (sessionId === null || saving.value || (enabled && !adultConfirmed)) return
    const session = sessionGeneration
    const abort = new AbortController()
    writeController = abort
    readGeneration++
    readController?.abort()
    conceal()
    saving.value = true
    try {
      await request<ContentPreferences>({ url: '/users/me/content-preferences', method: 'PUT', data: { showRestricted: enabled, adultConfirmed }, signal: abort.signal })
    } catch {
      // Reload the canonical setting even when a write fails or its response is lost.
    } finally {
      if (session === sessionGeneration && !abort.signal.aborted) {
        writeController = undefined
        saving.value = false
        await refresh()
      }
    }
  }

  function canShow(image: Pick<ImageInfo, 'contentRating'>) {
    return ready.value && (image.contentRating === 'GENERAL' || (image.contentRating === 'RESTRICTED' && showRestricted.value))
  }

  return { showRestricted, ready, loading, saving, failed, revision, bindSession, refresh, update, canShow }
})
