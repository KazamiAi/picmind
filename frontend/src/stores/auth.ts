import { defineStore } from 'pinia'
import { ref } from 'vue'
import { request } from '../api'
import type { User } from '../types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(null)
  const ready = ref(false)
  const checking = ref(false)
  let generation = 0
  let controller: AbortController | undefined
  let pending: Promise<void> | undefined
  const sender = crypto.randomUUID()
  const storageKey = 'picmind:auth-change'
  const channel = typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel(storageKey)
  const received = new Set<string>()

  function invalidate() {
    generation++
    controller?.abort()
    controller = undefined
    pending = undefined
    user.value = null
    ready.value = false
    checking.value = false
  }
  function broadcast(phase: 'changing' | 'settled') {
    const change = { sender, id: crypto.randomUUID(), phase }
    channel?.postMessage(change)
    try { localStorage.setItem(storageKey, JSON.stringify(change)) } catch { /* The broadcast channel still works if storage is disabled. */ }
  }
  function receive(change: unknown) {
    if (!change || typeof change !== 'object') return
    const value = change as { sender?: unknown; id?: unknown; phase?: unknown }
    if (value.sender === sender || typeof value.id !== 'string' || received.has(value.id)
      || (value.phase !== 'changing' && value.phase !== 'settled')) return
    received.add(value.id)
    if (received.size > 40) received.delete(received.values().next().value!)
    // A shared cookie may identify another account; the signal never supplies trusted identity.
    invalidate()
    if (value.phase === 'settled') void refreshIdentity()
  }
  if (channel) channel.onmessage = event => receive(event.data)
  window.addEventListener('storage', event => {
    if (event.key !== storageKey || !event.newValue) return
    try { receive(JSON.parse(event.newValue)) } catch { /* Ignore unrelated or malformed local signals. */ }
  })

  function refreshIdentity(): Promise<void> {
    if (pending) return pending
    const run = generation
    const abort = new AbortController()
    controller = abort
    checking.value = true
    const work = (async () => {
      try {
        const current = await request<User>({ url: '/auth/me', quiet: true, signal: abort.signal })
        if (run === generation && !abort.signal.aborted) user.value = current
      } catch {
        if (run === generation && !abort.signal.aborted) user.value = null
      } finally {
        if (run === generation && !abort.signal.aborted) {
          ready.value = true
          checking.value = false
          controller = undefined
          pending = undefined
        }
      }
    })()
    pending = work
    return work
  }
  async function restore() { await refreshIdentity() }

  async function login(email: string, password: string) {
    const run = ++generation
    controller?.abort()
    pending = undefined
    broadcast('changing')
    try {
      const current = await request<User>({ url: '/auth/login', method: 'POST', data: { email: email.trim().toLowerCase(), password } })
      if (run === generation) { user.value = current; ready.value = true; checking.value = false }
    } catch (error) {
      if (run === generation) await refreshIdentity()
      throw error
    } finally { broadcast('settled') }
  }
  async function logout() {
    invalidate()
    broadcast('changing')
    const run = generation
    try {
      await request({ url: '/auth/logout', method: 'POST' })
      if (run === generation) { user.value = null; ready.value = true }
    } catch (error) {
      if (run === generation) await refreshIdentity()
      throw error
    } finally { broadcast('settled') }
  }
  return { user, ready, checking, restore, refreshIdentity, login, logout }
})
