<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { request } from './api'
import { useAuthStore } from './stores/auth'
import { useContentPreferencesStore } from './stores/contentPreferences'
import { statusLabels, type ImageInfo, type Page } from './types'
import AuthPanel from './components/AuthPanel.vue'
import UploadDialog from './components/UploadDialog.vue'
import ImageDetail from './components/ImageDetail.vue'
import ProfilePanel from './components/ProfilePanel.vue'
import SocialPanel from './components/SocialPanel.vue'
import ContentPreferenceToggle from './components/ContentPreferenceToggle.vue'
import AdminPanel from './components/AdminPanel.vue'
import GalleryFilters from './components/GalleryFilters.vue'
import { defaultGalleryFilters, type GalleryFilters as GalleryFilterValues } from './galleryFilters'
import { hasAiExplanation } from './ai'

const auth = useAuthStore()
const preferences = useContentPreferencesStore()
const query = ref('')
const appliedQuery = ref('')
const galleryFilters = ref<GalleryFilterValues>(defaultGalleryFilters())
const hasSearchCriteria = computed(() => {
  const defaults = defaultGalleryFilters()
  return !!appliedQuery.value || (Object.keys(defaults) as (keyof GalleryFilterValues)[])
    .some(key => galleryFilters.value[key] !== defaults[key])
})
const page = ref(1)
const total = ref(0)
const images = ref<ImageInfo[]>([])
const loading = ref(false)
const failed = ref(false)
const uploading = ref(false)
const selectedId = ref<number | null>(null)
const connected = ref(false)
const revision = ref(0)
const socialRevision = ref(0)
const visibilityRevision = ref(0)
const section = ref<'gallery' | 'profile' | 'social' | 'admin'>('gallery')
const profileUserId = ref<number | null>(null)
const profileNavigation = ref(0)
const profileCollection = ref<'published' | 'drafts'>('published')
const socialTargetId = ref<number | null>(null)
const unread = ref(0)
let stream: EventSource | undefined
let reloadTimer: ReturnType<typeof setTimeout> | undefined
let requestVersion = 0
let galleryController: AbortController | undefined

async function load(quiet = false) {
  if (!auth.user || !preferences.ready) return
  const version = ++requestVersion
  galleryController?.abort()
  const abort = new AbortController()
  galleryController = abort
  if (!quiet) loading.value = true
  try {
    const data = await request<Page<ImageInfo>>({ url: '/images', params: { collection: 'published', grouped: true, query: appliedQuery.value, ...galleryFilters.value, page: page.value, size: 20 }, quiet, signal: abort.signal })
    if (version !== requestVersion || !auth.user || !preferences.ready || abort.signal.aborted) return
    images.value = data.records.filter(preferences.canShow)
    total.value = data.total
    failed.value = false
    if (page.value > 1 && !data.records.length) page.value = Math.max(1, Math.ceil(data.total / 20))
  } catch { if (version === requestVersion && !abort.signal.aborted) failed.value = true }
  finally { if (version === requestVersion) loading.value = false }
}
function scheduleReload() {
  clearTimeout(reloadTimer)
  reloadTimer = setTimeout(() => { revision.value++; void load(true) }, 300)
}
async function loadUnread() {
  if (!auth.user) return
  const userId = auth.user.id
  try {
    const data = await request<{ count: number }>({ url: '/social/unread', quiet: true })
    if (auth.user?.id === userId) unread.value = data.count
  }
  catch { /* A subsequent event or connection recovery retries the badge. */ }
}
function socialChanged() { socialRevision.value++; revision.value++; void loadUnread() }
function showProfile(userId: number, collection: 'published' | 'drafts' = 'published') {
  profileNavigation.value++
  profileCollection.value = collection
  profileUserId.value = userId
  section.value = 'profile'
  selectedId.value = null
}
function showMessages(userId: number) { socialTargetId.value = userId; section.value = 'social' }
function showGallery() { section.value = 'gallery'; selectedId.value = null }
function visibilityChanged(event: Event) {
  let imageId: number | null = null
  try {
    const payload = JSON.parse((event as MessageEvent).data)
    if (typeof payload.imageId === 'number') imageId = payload.imageId
  } catch { /* An unrecognized invalidation still clears visible content. */ }
  requestVersion++
  galleryController?.abort()
  images.value = imageId === null ? [] : images.value.filter(image => image.id !== imageId)
  total.value = 0
  if (imageId === null || selectedId.value === imageId) selectedId.value = null
  visibilityRevision.value++
  scheduleReload()
}
function startStream() {
  stream?.close()
  stream = new EventSource('/api/events', { withCredentials: true })
  const activeStream = stream
  stream.addEventListener('ready', async () => {
    await auth.refreshIdentity()
    if (stream !== activeStream || !auth.user) return
    connected.value = true
    void preferences.refresh()
    socialChanged()
  })
  stream.onerror = () => { connected.value = false }
  for (const event of ['image.analysis', 'image.published', 'image.like', 'image.comment', 'image.deleted', 'image.updated']) {
    stream.addEventListener(event, scheduleReload)
  }
  for (const event of ['social.follow', 'message.created', 'message.read']) stream.addEventListener(event, socialChanged)
  stream.addEventListener('user.updated', () => { scheduleReload(); socialChanged() })
  stream.addEventListener('content.preferences', () => void preferences.refresh())
  stream.addEventListener('image.visibility', visibilityChanged)
  stream.addEventListener('admin.review-queue', scheduleReload)
}
function resetSession() {
  auth.user = null
}
function restartGallerySearch() {
  requestVersion++
  galleryController?.abort()
  clearTimeout(reloadTimer)
  images.value = []
  total.value = 0
  loading.value = false
  failed.value = false
  if (page.value !== 1) page.value = 1
  else void load()
}
function search() {
  appliedQuery.value = query.value.trim()
  restartGallerySearch()
}
function clearSearch() { query.value = ''; search() }
function resetGalleryFilters() {
  query.value = ''
  appliedQuery.value = ''
  galleryFilters.value = defaultGalleryFilters()
}
function filterTag(tag: string) { query.value = tag; search() }
function uploaded(image: ImageInfo) {
  if (!auth.user) return
  showProfile(auth.user.id, image.publishRequested ? 'published' : 'drafts')
  revision.value++
  void load(true)
}
async function logout() {
  try { await auth.logout() } catch { /* Keep the current session until logout succeeds. */ }
}
watch(() => auth.user?.id, value => {
  requestVersion++
  galleryController?.abort()
  stream?.close()
  stream = undefined
  clearTimeout(reloadTimer)
  preferences.bindSession(value ?? null)
  connected.value = false
  images.value = []
  total.value = 0
  selectedId.value = null
  uploading.value = false
  loading.value = false
  failed.value = false
  query.value = ''
  appliedQuery.value = ''
  galleryFilters.value = defaultGalleryFilters()
  page.value = 1
  section.value = 'gallery'
  profileUserId.value = null
  socialTargetId.value = null
  unread.value = 0
  if (value) { profileUserId.value = value; void loadUnread(); startStream() }
}, { flush: 'sync' })
watch(() => preferences.revision, () => {
  requestVersion++
  galleryController?.abort()
  clearTimeout(reloadTimer)
  images.value = []
  total.value = 0
  selectedId.value = null
  loading.value = false
  failed.value = false
  profileNavigation.value++
}, { flush: 'sync' })
watch(galleryFilters, restartGallerySearch, { flush: 'sync' })
watch(() => preferences.ready, value => {
  if (!value) return
  revision.value++
  // A preference refresh temporarily conceals everything; normalize only its confirmed result.
  if (!preferences.showRestricted && galleryFilters.value.rating === 'restricted') {
    galleryFilters.value = { ...galleryFilters.value, rating: 'all' }
  } else restartGallerySearch()
})
watch(() => auth.user?.admin, value => { if (!value && section.value === 'admin') section.value = 'gallery' })
async function refreshContentOnFocus() {
  if (!auth.user) return
  await auth.refreshIdentity()
  if (auth.user) void preferences.refresh()
}
function refreshVisibleContent() { if (document.visibilityState === 'visible') void refreshContentOnFocus() }
watch(page, () => void load())
onMounted(() => { window.addEventListener('picmind:unauthorized', resetSession); window.addEventListener('focus', refreshContentOnFocus); document.addEventListener('visibilitychange', refreshVisibleContent); void auth.restore() })
onUnmounted(() => { stream?.close(); galleryController?.abort(); clearTimeout(reloadTimer); window.removeEventListener('picmind:unauthorized', resetSession); window.removeEventListener('focus', refreshContentOnFocus); document.removeEventListener('visibilitychange', refreshVisibleContent) })
</script>

<template>
  <div class="app-shell">
    <header class="site-header">
      <a href="/" class="brand" aria-label="PicMind 首页"><span class="brand-icon"><i></i><i></i><i></i><i></i></span><span>PicMind<span class="brand-dot">.</span></span></a>
      <nav v-if="auth.user" class="main-nav" aria-label="主导航"><button :class="{ active: section === 'gallery' }" @click="showGallery">发现灵感</button><button :class="{ active: section === 'profile' }" @click="showProfile(auth.user.id)">个人主页</button><button :class="{ active: section === 'social' }" @click="section = 'social'">关注与私信 <span v-if="unread" class="unread-badge">{{ unread > 99 ? '99+' : unread }}</span></button><button v-if="auth.user.admin" :class="{ active: section === 'admin' }" @click="section = 'admin'; selectedId = null">内容复核</button></nav>
      <div v-if="auth.user" class="header-account"><ContentPreferenceToggle v-if="section !== 'gallery'" /><el-button type="primary" class="header-compose" @click="uploading = true"><span aria-hidden="true">＋</span> 发布图片</el-button><button class="avatar small account-avatar" aria-label="打开我的主页" @click="showProfile(auth.user.id)"><img v-if="auth.user.avatar" :src="auth.user.avatar" alt="我的头像" /><span v-else>{{ auth.user.nickname.slice(0, 1) }}</span></button><span class="account-name">{{ auth.user.nickname }}</span><button class="text-button" @click="logout">退出</button></div>
      <span v-else class="header-caption">每一张图片，都值得被理解。</span>
    </header>

    <main v-if="!auth.ready" class="boot-loading" aria-live="polite">正在打开你的灵感空间…</main>
    <main v-else-if="!auth.user" class="page-container"><AuthPanel /></main>
    <main v-else-if="section === 'admin' && auth.user.admin && auth.checking" class="boot-loading" aria-live="polite">正在确认管理员身份…</main>
    <main v-else-if="section === 'admin' && auth.user.admin" class="page-container library-page"><AdminPanel :revision="revision" @changed="scheduleReload" /></main>
    <main v-else-if="!preferences.ready" class="boot-loading" aria-live="polite"><template v-if="preferences.failed"><span>内容显示设置暂时无法加载。</span><el-button @click="preferences.refresh()">重新加载</el-button></template><span v-else>正在加载你的内容显示设置…</span></main>
    <main v-else class="page-container library-page">
      <ProfilePanel v-if="section === 'profile' && profileUserId" :key="profileNavigation" v-model:collection="profileCollection" :user-id="profileUserId" :revision="revision + socialRevision" :visibility-revision="visibilityRevision" :connected="connected" @image="selectedId = $event" @message="showMessages" @compose="uploading = true" @changed="socialChanged(); scheduleReload()" />
      <SocialPanel v-else-if="section === 'social'" v-model:target-user-id="socialTargetId" :revision="socialRevision" @profile="showProfile" @changed="socialChanged" />
      <template v-else>
      <section class="gallery-section" aria-label="图片列表">
        <div class="gallery-page-heading"><div><p class="eyebrow">A FEED OF FRESH PERSPECTIVES</p><h1>发现灵感</h1><p class="gallery-subtitle">从一个关键词出发，找到喜欢的画面与故事。</p></div><div class="gallery-heading-meta"><span :class="['connection-state', { online: connected }]" role="status"><i></i>{{ connected ? '实时更新中' : '正在连接实时更新…' }}</span></div></div>
        <GalleryFilters v-model="galleryFilters" v-model:query="query" :applied-query="appliedQuery" :total="total" :loading="loading" @search="search" @reset="resetGalleryFilters" @clear-search="clearSearch" />
        <div v-loading="loading" class="gallery-area">
          <div v-if="failed && !loading" class="empty-state"><span class="empty-symbol">↻</span><h3>图库暂时没有连接上</h3><p>请确认服务已经启动，再试一次。</p><el-button @click="load()">重新加载</el-button></div>
          <div v-else-if="!images.length && !loading" class="empty-state"><span class="empty-symbol">▧</span><h3>{{ hasSearchCriteria ? '没有符合这些条件的图片' : '灵感广场，等你点亮' }}</h3><p>{{ hasSearchCriteria ? '试试其他关键词、扩大时间范围，或重置筛选条件。' : '点击右上角“发布图片”，在个人主页管理图片与仓库草稿。' }}</p><el-button v-if="hasSearchCriteria" @click="resetGalleryFilters">重置搜索与筛选</el-button></div>
          <div v-else class="image-grid">
            <article v-for="image in images" :key="image.id" class="image-card">
              <button class="image-open" :aria-label="`查看图片：${image.title}`" @click="selectedId = image.id"><img :src="image.url" :alt="hasAiExplanation(image) ? image.aiDescription : image.title" loading="lazy" /><span v-if="image.status !== 1" :class="['status-badge', `status-${image.status}`]">{{ image.status === 0 && !image.generateAiDescription ? '内容审核中' : statusLabels[image.status] }}</span><span v-if="image.contentRating === 'RESTRICTED'" class="restricted-badge">限制级 · 18+</span><span v-if="hasAiExplanation(image)" class="ai-explanation-badge">✦ AI 解读</span><span v-if="(image.publicationSize ?? 1) > 1" class="publication-badge">▧ {{ image.publicationSize }} 张</span><span class="image-hover">查看图片故事 ↗</span></button>
              <div class="card-info"><button class="card-title" @click="selectedId = image.id">{{ image.title }}</button><div class="tag-list card-tags"><button v-for="tag in image.aiTags.slice(0, 3)" :key="tag" @click="filterTag(tag)"># {{ tag }}</button><span v-if="image.status === 0" class="recognizing">{{ image.generateAiDescription ? '✦ AI 正在识别图片' : '正在审核图片内容' }}</span></div><div class="card-bottom"><button class="card-user author-name" @click="showProfile(image.userId)"><img v-if="image.userAvatar" :src="image.userAvatar" class="card-user-avatar" alt="作者头像" /><i v-else>{{ image.nickname.slice(0, 1) }}</i>{{ image.nickname }}</button><span class="card-stats"><span :class="{ liked: image.liked }">{{ image.liked ? '♥' : '♡' }} {{ image.likeCount }}</span><span>◌ {{ image.commentCount }}</span></span></div></div>
            </article>
          </div>
        </div>
        <el-pagination v-if="total > 20" v-model:current-page="page" :page-size="20" :total="total" layout="prev, pager, next" class="pagination" />
      </section>
      </template>
    </main>
    <footer class="site-footer"><span>PicMind · 图片有故事，灵感有回声。</span><span>MADE FOR YOUR CURIOSITY <span class="footer-star">✦</span></span></footer>
    <UploadDialog v-if="auth.user" v-model="uploading" @uploaded="uploaded" />
    <ImageDetail v-if="auth.user && preferences.ready" :key="preferences.revision" v-model="selectedId" :revision="revision" :visibility-revision="visibilityRevision" @changed="scheduleReload" @profile="showProfile" />
  </div>
</template>
