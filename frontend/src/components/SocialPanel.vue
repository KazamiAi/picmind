<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { request } from '../api'
import { useAuthStore } from '../stores/auth'
import '../social.css'

interface SocialUser {
  id: number
  nickname: string
  avatar: string
  createTime: string
  followerCount: number
  followingCount: number
  following: boolean
  followsYou: boolean
  friend: boolean
}
interface UserPage { records: SocialUser[]; total: number; page: number; size: number }
interface DirectMessage {
  id: number
  senderId: number
  recipientId: number
  content: string
  createTime: string
  readTime: string | null
}
interface Conversation { peer: SocialUser; lastMessage: DirectMessage | null; unreadCount: number }
type SocialTab = 'discover' | 'following' | 'followers' | 'friends' | 'messages'

const targetUserId = defineModel<number | null>('targetUserId', { default: null })
const props = defineProps<{ revision: number }>()
const emit = defineEmits<{ profile: [userId: number]; changed: [] }>()
const auth = useAuthStore()
const tab = ref<SocialTab>('discover')
const tabs: { key: SocialTab; label: string }[] = [
  { key: 'discover', label: '发现同好' }, { key: 'following', label: '我的关注' },
  { key: 'followers', label: '我的粉丝' }, { key: 'friends', label: '互关好友' },
  { key: 'messages', label: '私信' },
]
const query = ref('')
const appliedQuery = ref('')
const page = ref(1)
const total = ref(0)
const users = ref<SocialUser[]>([])
const listLoading = ref(false)
const listError = ref('')
const focusUser = ref<SocialUser | null>(null)
const focusLoading = ref(false)
const focusError = ref('')
const actionError = ref('')
const followingIds = ref(new Set<number>())
const conversations = ref<Conversation[]>([])
const conversationsLoading = ref(false)
const conversationsError = ref('')
const unread = ref(0)
const selectedPeer = ref<SocialUser | null>(null)
const messages = ref<DirectMessage[]>([])
const messagesLoading = ref(false)
const messageError = ref('')
const draft = ref('')
const sending = ref(false)
const messageList = ref<HTMLElement>()
const hasNewMessages = ref(false)
const failedAvatars = ref(new Set<string>())
const canSend = computed(() => Boolean(selectedPeer.value?.friend && auth.user))
const currentLabel = computed(() => tabs.find(item => item.key === tab.value)?.label ?? '发现同好')
const emptyText = computed(() => {
  if (tab.value === 'following') return ['还没有关注的人', '去发现同好，遇见值得关注的创作者。']
  if (tab.value === 'followers') return ['还没有粉丝', '分享你的图片与故事，让同好找到你。']
  if (tab.value === 'friends') return ['还没有互关好友', '彼此关注之后，就可以开启私信对话。']
  return [appliedQuery.value ? '还没有找到这位同好' : '还没有更多同好', appliedQuery.value ? '试试其他昵称，或清空搜索看看。' : '新的创作者会出现在这里。']
})
let listVersion = 0
let focusVersion = 0
let conversationVersion = 0
let messageVersion = 0
let refreshTimer: ReturnType<typeof setTimeout> | undefined
let disposed = false
let pendingTargetChatId: number | null = null
const readThrough = new Map<number, number>()
const readingPeers = new Set<number>()
const drafts = new Map<number, string>()

function errorText(error: unknown, fallback: string) {
  const cause = error as { response?: { data?: { message?: string }; status?: number }; message?: string }
  if (cause?.response?.status === 401) return '登录已过期，请重新登录。'
  return cause?.response?.data?.message || (cause instanceof Error && !cause.message.includes('Network') ? cause.message : '') || fallback
}
function initial(nickname: string) { return nickname?.trim().slice(0, 1) || '友' }
function avatarFailed(url: string) { failedAvatars.value.add(url) }
function formatTime(value: string, short = false) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return short
    ? date.toLocaleDateString('zh-CN', { month: 'numeric', day: 'numeric' })
    : date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false })
}
function relationship(user: SocialUser) {
  return user.id === auth.user?.id ? '这是你' : user.friend ? '互关好友' : user.followsYou ? '关注了你' : user.following ? '已关注' : '发现新的灵感'
}
function followLabel(user: SocialUser) { return user.following ? '取消关注' : user.followsYou ? '回关' : '＋ 关注' }
function updateUser(user: SocialUser) {
  users.value = users.value.map(item => item.id === user.id ? user : item)
  if (focusUser.value?.id === user.id) focusUser.value = user
  if (selectedPeer.value?.id === user.id) selectedPeer.value = user
  conversations.value = conversations.value.map(item => item.peer.id === user.id ? { ...item, peer: user } : item)
}

async function loadUsers(quiet = false) {
  if (!auth.user || tab.value === 'messages') return
  const run = ++listVersion
  const currentTab = tab.value
  if (!quiet) { listLoading.value = true; listError.value = '' }
  try {
    const result = await request<UserPage>({
      url: currentTab === 'discover' ? '/social/users' : `/social/${currentTab}`,
      params: { page: page.value, size: 20, ...(currentTab === 'discover' ? { query: appliedQuery.value } : {}) }, quiet: true,
    })
    if (disposed || run !== listVersion || tab.value !== currentTab) return
    users.value = result.records
    total.value = result.total
    listError.value = ''
    if (page.value > 1 && !result.records.length) page.value--
  } catch (error) {
    if (run === listVersion) listError.value = errorText(error, '同好列表暂时没有连接上，请稍后重试。')
  } finally { if (run === listVersion) listLoading.value = false }
}
async function loadFocus(quiet = false) {
  const id = targetUserId.value
  const run = ++focusVersion
  if (id === null || !auth.user) { focusUser.value = null; focusError.value = ''; focusLoading.value = false; return }
  if (!quiet) { focusUser.value = null; focusLoading.value = true; focusError.value = '' }
  try {
    const user = await request<SocialUser>({ url: `/social/users/${id}`, quiet: true })
    if (disposed || run !== focusVersion || targetUserId.value !== id) return
    focusUser.value = user
    focusError.value = ''
    if (pendingTargetChatId === id) {
      pendingTargetChatId = null
      if (user.friend && user.id !== auth.user?.id) await openChat(user)
    }
  } catch (error) {
    if (run === focusVersion) focusError.value = errorText(error, '暂时无法查看这位用户。')
  } finally { if (run === focusVersion) focusLoading.value = false }
}
async function loadConversations(quiet = false) {
  if (!auth.user) return
  const run = ++conversationVersion
  if (!quiet) { conversationsLoading.value = true; conversationsError.value = '' }
  try {
    const result = await request<Conversation[]>({ url: '/social/conversations', quiet: true })
    if (disposed || run !== conversationVersion) return
    conversations.value = result
    conversationsError.value = ''
    const peer = result.find(item => item.peer.id === selectedPeer.value?.id)?.peer
    if (peer) selectedPeer.value = peer
    else if (selectedPeer.value) {
      const currentId = selectedPeer.value.id
      const currentUser = await request<SocialUser>({ url: `/social/users/${currentId}`, quiet: true })
      if (!disposed && run === conversationVersion && selectedPeer.value?.id === currentId) selectedPeer.value = currentUser
    }
  } catch (error) {
    if (run === conversationVersion) conversationsError.value = errorText(error, '会话暂时没有连接上，请稍后重试。')
  } finally { if (run === conversationVersion) conversationsLoading.value = false }
}
async function loadUnread() {
  if (!auth.user) return
  try {
    const result = await request<{ count: number }>({ url: '/social/unread', quiet: true })
    if (!disposed) unread.value = result.count
  } catch { /* Lists keep their last known unread counts until the next refresh. */ }
}
function nearBottom() {
  const list = messageList.value
  return !list || list.scrollHeight - list.scrollTop - list.clientHeight < 75
}
async function scrollMessages(smooth = false) {
  await nextTick()
  messageList.value?.scrollTo({ top: messageList.value.scrollHeight, behavior: smooth ? 'smooth' : 'auto' })
  hasNewMessages.value = false
}
async function markRead() {
  const peer = selectedPeer.value
  const lastId = messages.value.at(-1)?.id ?? 0
  if (!peer?.friend || !lastId || tab.value !== 'messages' || document.visibilityState !== 'visible' || !document.hasFocus()) return
  if (readingPeers.has(peer.id) || (readThrough.get(peer.id) ?? 0) >= lastId) return
  readingPeers.add(peer.id)
  try {
    const result = await request<{ updated: number; unreadCount: number }>({ url: `/social/messages/${peer.id}/read`, method: 'PUT', data: { throughId: lastId }, quiet: true })
    if (disposed) return
    readThrough.set(peer.id, lastId)
    unread.value = result.unreadCount
    await loadConversations(true)
    emit('changed')
  } catch { /* A changed friendship or lost connection will be checked again on the next refresh. */ }
  finally { readingPeers.delete(peer.id) }
}
async function loadMessages(quiet = false) {
  const peer = selectedPeer.value
  if (!peer || !auth.user || tab.value !== 'messages') return
  const run = ++messageVersion
  const wasAtBottom = nearBottom()
  const previousLastId = messages.value.at(-1)?.id
  if (!quiet) { messagesLoading.value = true; messageError.value = '' }
  try {
    const rows = await request<DirectMessage[]>({ url: `/social/messages/${peer.id}`, params: { afterId: 0 }, quiet: true })
    if (disposed || run !== messageVersion || selectedPeer.value?.id !== peer.id) return
    messages.value = rows
    messageError.value = ''
    if (!quiet || wasAtBottom) await scrollMessages()
    else if (rows.at(-1)?.id !== previousLastId) hasNewMessages.value = true
    await markRead()
  } catch (error) {
    if (run === messageVersion) messageError.value = errorText(error, '消息暂时没有连接上，稍后可以重试。')
  } finally { if (run === messageVersion) messagesLoading.value = false }
}
async function refresh(quiet = false) {
  if (!auth.user || disposed) return
  await Promise.allSettled([
    tab.value === 'messages' ? loadConversations(quiet) : loadUsers(quiet),
    tab.value === 'messages' && selectedPeer.value ? loadMessages(quiet) : Promise.resolve(),
    targetUserId.value !== null ? loadFocus(true) : Promise.resolve(), loadUnread(),
  ])
}
function search() {
  appliedQuery.value = query.value.trim()
  if (page.value !== 1) page.value = 1
  else void loadUsers()
}
async function toggleFollow(user: SocialUser) {
  if (followingIds.value.has(user.id) || user.id === auth.user?.id) return
  followingIds.value.add(user.id)
  actionError.value = ''
  try {
    const result = await request<SocialUser>({ url: `/social/users/${user.id}/follow`, method: user.following ? 'DELETE' : 'PUT', quiet: true })
    if (disposed) return
    updateUser(result)
    emit('changed')
    await Promise.allSettled([loadUsers(true), loadConversations(true), loadUnread()])
  } catch (error) { actionError.value = errorText(error, '关注操作没有完成，请稍后再试。') }
  finally { followingIds.value.delete(user.id) }
}
async function openChat(user: SocialUser) {
  if (user.id === auth.user?.id) return
  if (selectedPeer.value?.id !== user.id) {
    if (selectedPeer.value) drafts.set(selectedPeer.value.id, draft.value)
    messageVersion++
    selectedPeer.value = user
    messages.value = []
    draft.value = drafts.get(user.id) ?? ''
    messageError.value = ''
    hasNewMessages.value = false
  }
  if (tab.value !== 'messages') tab.value = 'messages'
  else await loadMessages()
}
async function sendMessage() {
  const peer = selectedPeer.value
  const content = draft.value.trim()
  if (!peer || !canSend.value || !content || sending.value || messagesLoading.value) return
  if (content.length > 1000) { messageError.value = '每条消息最多可以写 1000 个字。'; return }
  const currentDraft = draft.value
  sending.value = true
  messageError.value = ''
  try {
    const result = await request<DirectMessage>({ url: `/social/messages/${peer.id}`, method: 'POST', data: { content }, quiet: true })
    if (disposed) return
    if (drafts.get(peer.id) === currentDraft) drafts.delete(peer.id)
    if (selectedPeer.value?.id === peer.id) {
      messageVersion++
      messagesLoading.value = false
      if (!messages.value.some(item => item.id === result.id)) messages.value = [...messages.value, result].slice(-50)
      if (draft.value === currentDraft) draft.value = ''
      await scrollMessages(true)
    }
    await loadConversations(true)
    emit('changed')
  } catch (error) {
    if (selectedPeer.value?.id === peer.id) messageError.value = errorText(error, '消息未发送，请保留内容并重试。')
    await loadConversations(true)
  } finally { sending.value = false }
}
function visibilityChanged() {
  if (document.visibilityState === 'visible') { void loadMessages(true); void loadUnread() }
}
watch(tab, () => {
  listVersion++
  listLoading.value = false
  listError.value = ''
  actionError.value = ''
  page.value = 1
  users.value = []
  total.value = 0
  if (tab.value === 'messages') { void loadConversations(); void loadMessages() }
  else void loadUsers()
})
watch(page, () => { if (tab.value !== 'messages') void loadUsers() })
watch(draft, value => { if (selectedPeer.value) drafts.set(selectedPeer.value.id, value) }, { flush: 'sync' })
watch(targetUserId, () => {
  pendingTargetChatId = targetUserId.value
  if (targetUserId.value !== null && tab.value === 'messages') tab.value = 'discover'
  void loadFocus()
}, { immediate: true })
watch(() => props.revision, () => {
  clearTimeout(refreshTimer)
  refreshTimer = setTimeout(() => { void refresh(true) }, 180)
})
watch(() => auth.user?.id, id => {
  listVersion++; focusVersion++; conversationVersion++; messageVersion++
  users.value = []; conversations.value = []; messages.value = []; selectedPeer.value = null
  unread.value = 0; readThrough.clear(); drafts.clear(); draft.value = ''; actionError.value = ''
  if (id) { void refresh(); void loadConversations(true) }
}, { immediate: true })
onMounted(() => {
  document.addEventListener('visibilitychange', visibilityChanged)
  window.addEventListener('focus', visibilityChanged)
})
onUnmounted(() => {
  disposed = true
  listVersion++; focusVersion++; conversationVersion++; messageVersion++
  clearTimeout(refreshTimer)
  document.removeEventListener('visibilitychange', visibilityChanged)
  window.removeEventListener('focus', visibilityChanged)
})
</script>

<template>
  <section class="social-panel" aria-label="同好与私信">
    <div class="social-heading">
      <div><p class="eyebrow">GOOD PICTURES. GOOD CONNECTIONS.</p><h1>让灵感，遇见同好。</h1><p>关注喜欢的创作者，彼此关注后，就可以私信分享更多故事。</p></div>
      <span class="social-hero-mark" aria-hidden="true">✳</span>
    </div>

    <div v-if="targetUserId !== null" class="social-spotlight" v-loading="focusLoading">
      <button class="social-spotlight-close" aria-label="收起用户资料" @click="targetUserId = null">×</button>
      <div v-if="focusError" class="social-error" role="alert">{{ focusError }} <el-button size="small" @click="loadFocus()">重试</el-button></div>
      <template v-else-if="focusUser">
        <button class="social-identity" @click="emit('profile', focusUser.id)"><span class="social-avatar social-avatar-large"><img v-if="focusUser.avatar && !failedAvatars.has(focusUser.avatar)" :src="focusUser.avatar" alt="" @error="avatarFailed(focusUser.avatar)" /><span v-else>{{ initial(focusUser.nickname) }}</span></span><span><strong>{{ focusUser.nickname }}</strong><small>{{ focusUser.followingCount }} 关注 · {{ focusUser.followerCount }} 粉丝</small></span></button>
        <span :class="['social-relationship', { mutual: focusUser.friend }]">{{ relationship(focusUser) }}</span>
        <div class="social-user-actions"><el-button @click="emit('profile', focusUser.id)">查看主页 ↗</el-button><el-button v-if="focusUser.id !== auth.user?.id" :type="focusUser.following ? 'default' : 'primary'" :loading="followingIds.has(focusUser.id)" @click="toggleFollow(focusUser)">{{ followLabel(focusUser) }}</el-button><el-button v-if="focusUser.friend" type="primary" plain @click="openChat(focusUser)">发消息</el-button></div>
      </template>
    </div>

    <div class="social-tabs" role="tablist" aria-label="社区分类">
      <button v-for="item in tabs" :id="`social-tab-${item.key}`" :key="item.key" role="tab" :aria-selected="tab === item.key" aria-controls="social-content" :class="{ active: tab === item.key }" @click="tab = item.key">{{ item.label }}<span v-if="item.key === 'messages' && unread" class="social-unread" :aria-label="`${unread} 条未读消息`">{{ unread > 99 ? '99+' : unread }}</span></button>
    </div>
    <p v-if="actionError" class="social-error" role="alert">{{ actionError }}</p>

    <div id="social-content" role="tabpanel" :aria-labelledby="`social-tab-${tab}`">
      <template v-if="tab !== 'messages'">
        <div class="social-list-toolbar"><h2>{{ currentLabel }}<span>{{ total }}</span></h2><form v-if="tab === 'discover'" class="social-search" @submit.prevent="search"><el-input v-model="query" placeholder="搜索创作者昵称" maxlength="50" clearable aria-label="搜索创作者昵称" @clear="search" /><el-button native-type="submit" :loading="listLoading">搜索</el-button></form><el-button v-else :loading="listLoading" @click="loadUsers()">刷新</el-button></div>
        <p v-if="tab === 'friends'" class="social-section-note">互相关注的好友会出现在这里，可以直接开启私信。</p>
        <div class="social-list-area" v-loading="listLoading">
          <div v-if="listError" class="social-empty"><span aria-hidden="true">↻</span><h3>暂时无法读取同好列表</h3><p role="alert">{{ listError }}</p><el-button @click="loadUsers()">重新加载</el-button></div>
          <div v-else-if="!users.length && !listLoading" class="social-empty"><span aria-hidden="true">✧</span><h3>{{ emptyText[0] }}</h3><p>{{ emptyText[1] }}</p><el-button v-if="tab !== 'discover'" @click="tab = 'discover'">去发现同好 ↗</el-button><el-button v-else-if="appliedQuery" @click="query = ''; search()">清空搜索</el-button></div>
          <div v-else class="social-user-grid">
            <article v-for="user in users" :key="user.id" class="social-user-card">
              <button class="social-user-main" @click="emit('profile', user.id)"><span class="social-avatar social-avatar-large"><img v-if="user.avatar && !failedAvatars.has(user.avatar)" :src="user.avatar" alt="" loading="lazy" @error="avatarFailed(user.avatar)" /><span v-else>{{ initial(user.nickname) }}</span></span><strong>{{ user.nickname }}</strong><small>查看个人主页 ↗</small></button>
              <span :class="['social-relationship', { mutual: user.friend }]">{{ relationship(user) }}</span>
              <p class="social-user-stats"><span>{{ user.followingCount }} <small>关注</small></span><span>{{ user.followerCount }} <small>粉丝</small></span></p>
              <div class="social-card-actions"><el-button v-if="user.id !== auth.user?.id" :type="user.following ? 'default' : 'primary'" :loading="followingIds.has(user.id)" @click="toggleFollow(user)">{{ followLabel(user) }}</el-button><el-button v-if="user.friend" plain @click="openChat(user)">发消息</el-button><el-button v-if="user.id === auth.user?.id" @click="emit('profile', user.id)">我的主页</el-button></div>
            </article>
          </div>
        </div>
        <el-pagination v-if="total > 20" v-model:current-page="page" :page-size="20" :total="total" layout="prev, pager, next" class="pagination" />
      </template>

      <div v-else class="social-messaging">
        <aside class="social-conversation-sidebar" aria-label="会话列表" v-loading="conversationsLoading">
          <div class="social-conversation-heading"><h2>我的私信</h2><button class="social-link" :disabled="conversationsLoading" @click="loadConversations()">刷新</button></div>
          <div v-if="conversationsError" class="social-sidebar-empty"><p class="social-error" role="alert">{{ conversationsError }}</p><el-button size="small" @click="loadConversations()">重新加载</el-button></div>
          <div v-else-if="!conversations.length && !conversationsLoading" class="social-sidebar-empty"><p>还没有私信会话</p><span>从互关好友开始一段对话。</span><el-button size="small" @click="tab = 'friends'">查看好友</el-button></div>
          <div v-else class="social-conversations">
            <button v-for="conversation in conversations" :key="conversation.peer.id" :class="['social-conversation', { active: selectedPeer?.id === conversation.peer.id }]" @click="openChat(conversation.peer)"><span class="social-avatar"><img v-if="conversation.peer.avatar && !failedAvatars.has(conversation.peer.avatar)" :src="conversation.peer.avatar" alt="" @error="avatarFailed(conversation.peer.avatar)" /><span v-else>{{ initial(conversation.peer.nickname) }}</span></span><span class="social-conversation-summary"><strong>{{ conversation.peer.nickname }}</strong><small>{{ conversation.lastMessage ? `${conversation.lastMessage.senderId === auth.user?.id ? '我：' : ''}${conversation.lastMessage.content}` : conversation.peer.friend ? '你们已互关，打个招呼吧' : '暂无消息' }}</small></span><span class="social-conversation-meta"><time v-if="conversation.lastMessage">{{ formatTime(conversation.lastMessage.createTime, true) }}</time><span v-if="conversation.unreadCount" class="social-unread" :aria-label="`${conversation.unreadCount} 条未读消息`">{{ conversation.unreadCount > 99 ? '99+' : conversation.unreadCount }}</span></span></button>
          </div>
        </aside>

        <section v-if="selectedPeer" class="social-chat" :aria-label="`与 ${selectedPeer.nickname} 的私信`">
          <div class="social-chat-heading"><button class="social-identity" @click="emit('profile', selectedPeer.id)"><span class="social-avatar"><img v-if="selectedPeer.avatar && !failedAvatars.has(selectedPeer.avatar)" :src="selectedPeer.avatar" alt="" @error="avatarFailed(selectedPeer.avatar)" /><span v-else>{{ initial(selectedPeer.nickname) }}</span></span><span><strong>{{ selectedPeer.nickname }}</strong><small>{{ selectedPeer.friend ? '互关好友 · 私信实时更新' : '当前未互关 · 历史消息可查看' }}</small></span></button><button class="social-link" @click="emit('profile', selectedPeer.id)">查看主页 ↗</button></div>
          <div v-if="messageError" class="social-chat-error" role="alert"><span>{{ messageError }}</span><button class="social-link" :disabled="messagesLoading" @click="loadMessages()">重新加载</button></div>
          <div class="social-message-wrap" v-loading="messagesLoading">
            <div ref="messageList" class="social-message-list" aria-live="polite" aria-relevant="additions text" @scroll="nearBottom() && (hasNewMessages = false)">
              <p class="social-chat-note">{{ messages.length ? '显示最近 50 条消息' : messagesLoading ? '正在读取消息…' : '从一句你好，开启新的灵感。' }}</p>
              <article v-for="message in messages" :key="message.id" :class="['social-message', { mine: message.senderId === auth.user?.id }]"><p>{{ message.content }}</p><small><time>{{ formatTime(message.createTime) }}</time><span v-if="message.senderId === auth.user?.id">{{ message.readTime ? '已读' : '已发送' }}</span></small></article>
            </div>
            <button v-if="hasNewMessages" class="social-new-messages" @click="scrollMessages(true)">有新消息 · 查看 ↓</button>
          </div>
          <form class="social-message-form" @submit.prevent="sendMessage"><p v-if="!canSend" class="social-chat-restriction">互相关注后才能发送消息。<button v-if="!selectedPeer.following" class="social-link" :disabled="followingIds.has(selectedPeer.id)" type="button" @click="toggleFollow(selectedPeer)">{{ selectedPeer.followsYou ? '回关成为好友' : '先关注对方' }}</button></p><el-input v-model="draft" type="textarea" :rows="3" maxlength="1000" show-word-limit resize="none" :disabled="!canSend" :placeholder="canSend ? '写下想和好友分享的故事…' : '彼此关注后，就可以发送消息'" aria-label="私信内容" @keydown.ctrl.enter.prevent="sendMessage" @keydown.meta.enter.prevent="sendMessage" /><div class="social-composer-actions"><small>Ctrl / ⌘ + Enter 发送</small><el-button native-type="submit" type="primary" :loading="sending" :disabled="!canSend || !draft.trim() || messagesLoading">发送消息 ↗</el-button></div></form>
        </section>
        <section v-else class="social-chat social-chat-placeholder"><span aria-hidden="true">✉</span><h3>聊聊图片之外的故事</h3><p>选择一位好友，开始你们的私信对话。</p><small>只有互相关注的用户可以互发消息。</small></section>
      </div>
    </div>
  </section>
</template>
