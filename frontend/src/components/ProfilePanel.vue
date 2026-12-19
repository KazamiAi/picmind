<script setup lang="ts">
import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { request } from '../api'
import { useAuthStore } from '../stores/auth'
import { useContentPreferencesStore } from '../stores/contentPreferences'
import { statusLabels, type ImageInfo, type Page, type User } from '../types'
import AvatarCropDialog from './AvatarCropDialog.vue'
import { hasAiExplanation } from '../ai'

const props = defineProps<{ userId: number; revision: number; connected?: boolean; visibilityRevision?: number }>()
const collection = defineModel<'published' | 'drafts'>('collection', { default: 'published' })
const emit = defineEmits<{ image: [id: number]; message: [userId: number]; changed: []; compose: [] }>()
interface Profile { id: number; nickname: string; avatar: string; bio: string; avatarSize: number; createTime: string; imageCount: number }
interface Relation { followerCount: number; followingCount: number; following: boolean; followsYou: boolean; friend: boolean }
const auth = useAuthStore()
const preferences = useContentPreferencesStore()
const own = computed(() => props.userId === auth.user?.id)
const profile = ref<Profile | null>(null)
const relation = ref<Relation | null>(null)
const images = ref<ImageInfo[]>([])
const total = ref(0), page = ref(1)
const searchInput = ref(''), query = ref('')
const loading = ref(false), failed = ref(false), saving = ref(false), following = ref(false)
const editing = ref(false), cropping = ref(false)
const form = reactive({ nickname: '', bio: '' })
const collectionTitle = computed(() => collection.value === 'drafts' ? '个人仓库' : '我的图库')
let generation = 0
let disposed = false
let refreshTimer: ReturnType<typeof setTimeout> | undefined
let controller: AbortController | undefined

async function load(quiet = false) {
  if (!preferences.ready) return
  const id = props.userId
  const current = ++generation
  const isOwn = own.value
  const selectedCollection = collection.value
  const selectedPage = page.value
  const selectedQuery = query.value
  controller?.abort()
  const abort = new AbortController()
  controller = abort
  if (!quiet) loading.value = true
  try {
    const [info, connection, pictures] = await Promise.all([
      request<Profile>({ url: `/users/${id}`, quiet, signal: abort.signal }),
      request<Relation>({ url: `/social/users/${id}`, quiet, signal: abort.signal }),
      request<Page<ImageInfo>>({
        url: isOwn ? '/images' : `/users/${id}/images`,
        params: isOwn
          ? { mine: true, grouped: true, page: selectedPage, size: 20, collection: selectedCollection, query: selectedQuery }
          : { grouped: true, page: selectedPage, size: 20, collection: 'published' },
        quiet, signal: abort.signal,
      }),
    ])
    if (current !== generation || disposed || id !== props.userId || isOwn !== own.value || abort.signal.aborted || !preferences.ready) return
    profile.value = info
    relation.value = connection
    images.value = pictures.records.filter(preferences.canShow)
    total.value = pictures.total
    failed.value = false
    if (!editing.value) { form.nickname = info.nickname; form.bio = info.bio }
    if (selectedPage > 1 && !pictures.records.length) page.value = Math.max(1, Math.ceil(pictures.total / 20))
  } catch { if (current === generation && !disposed && !abort.signal.aborted) failed.value = true }
  finally { if (current === generation && !disposed) loading.value = false }
}

function loadFirstPage() {
  generation++
  clearTimeout(refreshTimer)
  images.value = []
  total.value = 0
  failed.value = false
  if (page.value !== 1) page.value = 1
  else void load()
}

function search() {
  const next = searchInput.value.trim().slice(0, 100)
  searchInput.value = next
  if (next === query.value) return
  query.value = next
  loadFirstPage()
}

function clearSearch() { searchInput.value = ''; search() }
function toggleEditing() {
  editing.value = !editing.value
  if (profile.value) { form.nickname = profile.value.nickname; form.bio = profile.value.bio }
}

watch([() => props.userId, () => auth.user?.id], () => {
  generation++
  clearTimeout(refreshTimer)
  page.value = 1
  searchInput.value = ''
  query.value = ''
  profile.value = null
  relation.value = null
  images.value = []
  total.value = 0
  editing.value = false
  cropping.value = false
  void load()
}, { immediate: true })
watch(collection, () => { searchInput.value = ''; query.value = ''; loadFirstPage() })
watch(page, () => void load())
watch(() => props.revision, () => {
  clearTimeout(refreshTimer)
  refreshTimer = setTimeout(() => void load(true), 250)
})
watch(() => props.visibilityRevision, () => {
  generation++
  controller?.abort()
  clearTimeout(refreshTimer)
  images.value = []
  total.value = 0
  void load(true)
}, { flush: 'sync' })

async function save() {
  if (!form.nickname.trim()) return void ElMessage.warning('昵称不能为空')
  if (saving.value || !own.value) return
  const id = props.userId
  saving.value = true
  try {
    const user = await request<User>({ url: '/users/me', method: 'PUT', data: { ...form } })
    if (auth.user?.id === user.id) auth.user = user
    if (disposed || id !== props.userId) return
    editing.value = false
    await load(true)
    emit('changed')
    ElMessage.success('个人资料已更新')
  } catch { /* Keep the profile draft. */ }
  finally { saving.value = false }
}

async function follow() {
  if (!relation.value || following.value) return
  const id = props.userId
  following.value = true
  try {
    await request({ url: `/social/users/${id}/follow`, method: relation.value.following ? 'DELETE' : 'PUT' })
    if (disposed || id !== props.userId) return
    await load(true)
    emit('changed')
  } catch { /* Reported by the interceptor. */ }
  finally { following.value = false }
}

function imageStatus(image: ImageInfo) {
  if (!image.publishRequested) return '仓库草稿'
  if (image.status === 1) return '已发布'
  if (image.status === 0 && !image.generateAiDescription) return '内容审核中'
  return statusLabels[image.status]
}

function avatarUpdated(user: User) { auth.user = user; void load(true); emit('changed') }
onUnmounted(() => { disposed = true; generation++; controller?.abort(); clearTimeout(refreshTimer) })
</script>

<template>
  <section v-loading="loading && !profile" class="profile-page profile-workspace">
    <div v-if="failed && !profile" class="empty-state">
      <h3>主页暂时无法加载</h3><p>请稍后重试。</p><el-button @click="load()">重新加载</el-button>
    </div>
    <template v-if="profile">
      <header class="workspace-profile">
        <div class="workspace-identity-row">
          <button v-if="own" class="profile-avatar workspace-avatar editable" aria-label="更换头像" @click="cropping = true">
            <img v-if="profile.avatar" :src="profile.avatar" alt="我的头像" /><span v-else>{{ profile.nickname.slice(0, 1) }}</span><small>更换头像</small>
          </button>
          <div v-else class="profile-avatar workspace-avatar">
            <img v-if="profile.avatar" :src="profile.avatar" :alt="`${profile.nickname} 的头像`" /><span v-else>{{ profile.nickname.slice(0, 1) }}</span>
          </div>
          <div class="workspace-identity">
            <span class="workspace-caption">{{ own ? '个人主页' : '创作者主页' }}</span>
            <h1>{{ profile.nickname }}</h1>
            <p>{{ profile.bio || (own ? '在这里管理图片、整理草稿，记录每一次灵感。' : '在这里记录图片与灵感。') }}</p>
          </div>
          <div class="profile-buttons workspace-actions">
            <el-button v-if="own" :disabled="saving" @click="toggleEditing">{{ editing ? '取消编辑' : '编辑资料' }}</el-button>
            <template v-else>
              <el-button :type="relation?.following ? 'default' : 'primary'" :loading="following" @click="follow">{{ relation?.friend ? '互相关注 · 取消' : relation?.following ? '已关注 · 取消' : '＋ 关注' }}</el-button>
              <el-button :disabled="!relation?.friend" @click="emit('message', userId)">{{ relation?.friend ? '发送私信' : '互关后可私信' }}</el-button>
            </template>
          </div>
        </div>
        <div class="workspace-summary">
          <dl class="workspace-metrics" aria-label="主页统计">
            <div><dt>{{ own ? '图片总数' : '公开图片' }}</dt><dd>{{ profile.imageCount }}</dd></div>
            <div><dt>关注</dt><dd>{{ relation?.followingCount || 0 }}</dd></div>
            <div><dt>粉丝</dt><dd>{{ relation?.followerCount || 0 }}</dd></div>
          </dl>
          <div class="workspace-profile-meta">
            <span v-if="relation?.followsYou && !own" class="workspace-relationship">{{ relation.friend ? '你们已是互关好友' : '对方已关注你' }}</span>
            <span>加入于 {{ new Date(profile.createTime).toLocaleDateString('zh-CN') }}</span>
          </div>
        </div>
        <form v-if="editing && own" class="workspace-edit" @submit.prevent="save">
          <div class="workspace-edit-fields">
            <div><label for="profile-nickname">昵称</label><el-input id="profile-nickname" v-model="form.nickname" maxlength="40" show-word-limit :disabled="saving" /></div>
            <div><label for="profile-bio">个人简介</label><el-input id="profile-bio" v-model="form.bio" type="textarea" :rows="2" maxlength="300" show-word-limit :disabled="saving" /></div>
          </div>
          <el-button native-type="submit" type="primary" :loading="saving">保存资料</el-button>
        </form>
      </header>

      <section class="workspace-library" :aria-label="own ? collectionTitle : '发布的图片'">
        <div class="workspace-library-heading">
          <div v-if="own" class="collection-tabs workspace-tabs" role="group" aria-label="个人图片分类">
            <button :class="{ active: collection === 'published' }" :aria-pressed="collection === 'published'" @click="collection = 'published'">我的图库</button>
            <button :class="{ active: collection === 'drafts' }" :aria-pressed="collection === 'drafts'" @click="collection = 'drafts'">个人仓库 <span class="private-label">私密</span></button>
          </div>
          <h2 v-else>发布的图片</h2>
          <span :class="['connection-state', 'workspace-connection', { online: connected }]" role="status"><i></i>{{ connected ? '实时更新已连接' : '实时连接恢复中' }}</span>
        </div>
        <div class="workspace-library-toolbar">
          <p class="workspace-library-note"><strong>{{ total }} 组作品</strong><span>{{ own ? collection === 'drafts' ? '仅自己可见，点击作品逐张编辑，也可整组发布。' : '按作品汇总，点击可切换图片、查看逐张处理进度。' : '只展示审核通过且符合显示设置的图片。' }}</span></p>
          <form v-if="own" class="search-form workspace-search" role="search" @submit.prevent="search">
            <label class="visually-hidden" for="profile-image-search">搜索{{ collectionTitle }}</label>
            <el-input id="profile-image-search" v-model="searchInput" maxlength="100" clearable placeholder="搜索标题、介绍或标签" @clear="clearSearch" />
            <el-button native-type="submit">搜索</el-button>
          </form>
        </div>
        <div v-if="query && own" class="search-summary workspace-search-summary"><span>“{{ query }}” · {{ total }} 个结果</span><button type="button" class="text-button" @click="clearSearch">清除搜索</button></div>
        <div v-if="failed && images.length" class="workspace-refresh-note" role="status"><span>暂时无法刷新，已保留当前内容。</span><button class="text-button" @click="load()">重新加载</button></div>

        <div v-loading="loading" class="workspace-gallery">
          <div v-if="failed && !images.length && !loading" class="empty-state">
            <h3>图片暂时无法加载</h3><p>请稍后重试。</p><el-button @click="load()">重新加载</el-button>
          </div>
          <div v-else-if="!images.length && !loading" class="empty-state workspace-empty">
            <span class="empty-symbol" aria-hidden="true">{{ query ? '⌕' : collection === 'drafts' && own ? '▤' : '▧' }}</span>
            <h3>{{ query ? '没有找到相关图片' : own ? collection === 'drafts' ? '把还没完成的灵感，先存放在这里' : '你的图片故事，从这里开始' : '还没有公开图片' }}</h3>
            <p>{{ query ? '换个关键词，或清除搜索查看当前分类的全部图片。' : own ? collection === 'drafts' ? '发布图片时选择“存入个人仓库”，准备好后再继续编辑、发布。' : '上传图片、写下故事，发布后的内容和处理进度都会汇总在这里。' : '关注后，下一次灵感或许就在这里相遇。' }}</p>
            <button v-if="query" class="text-button workspace-empty-link" @click="clearSearch">查看全部{{ collectionTitle }} ↗</button>
            <button v-else-if="own" class="text-button workspace-empty-link" @click="emit('compose')">开始创作 ↗</button>
          </div>
          <div v-else class="image-grid workspace-image-grid">
            <article v-for="image in images" :key="image.id" class="image-card">
              <button class="image-open" :aria-label="`${image.publishRequested ? '查看' : '继续编辑'}图片：${image.title}`" @click="emit('image', image.id)">
                <img :src="image.url" :alt="image.title" loading="lazy" />
                <span v-if="own || image.status !== 1" :class="['status-badge', image.publishRequested ? `status-${image.status}` : 'status-draft']">{{ imageStatus(image) }}</span>
                <span v-if="image.contentRating === 'RESTRICTED'" class="restricted-badge">限制级 · 18+</span>
                <span v-if="hasAiExplanation(image)" class="ai-explanation-badge">✦ AI 解读</span>
                <span v-if="(image.publicationSize ?? 1) > 1" class="publication-badge">▧ {{ image.publicationSize }} 张</span>
              </button>
              <div class="card-info">
                <button class="card-title" @click="emit('image', image.id)">{{ image.title }}</button>
                <p class="profile-image-description">{{ image.userDescription || (hasAiExplanation(image) ? image.aiDescription : '') || (image.publishRequested ? '点击图片查看内容与处理详情。' : '等待写下这张图片的故事。') }}</p>
                <div v-if="image.aiTags.length" class="tag-list card-tags workspace-card-tags"><span v-for="tag in image.aiTags.slice(0, 3)" :key="tag">{{ tag }}</span></div>
                <div v-else class="workspace-card-note">{{ !image.publishRequested ? image.reviewFeedback || image.failureReason ? '参考上次反馈修改后，重新提交审核' : image.generateAiDescription ? '发布时生成 AI 解释' : '不生成 AI 解释' : image.status === 3 ? '点击详情可修改内容或重试处理' : image.status === 4 ? '等待进一步复核，当前仅自己可见' : image.status === 2 ? '查看原因，修改并重新提交 ↗' : image.status === 0 ? '处理完成后自动更新' : image.generateAiDescription ? '图片已发布' : '保留你的原创表达' }}</div>
                <div class="card-bottom">
                  <template v-if="image.publishRequested"><span>♡ {{ image.likeCount }} <span class="workspace-comment-count">评论 {{ image.commentCount }}</span></span><span>{{ new Date(image.createTime).toLocaleDateString('zh-CN', { month: 'numeric', day: 'numeric' }) }}</span></template>
                  <template v-else><span>仅自己可见</span><button class="text-button draft-edit-link" @click="emit('image', image.id)">继续编辑 ↗</button></template>
                </div>
              </div>
            </article>
          </div>
        </div>
        <el-pagination v-if="total > 20" v-model:current-page="page" :page-size="20" :total="total" layout="prev, pager, next" class="pagination" />
      </section>
    </template>
    <AvatarCropDialog v-if="own" v-model="cropping" @updated="avatarUpdated" />
  </section>
</template>

<style scoped>
.profile-workspace { padding-top: 28px; }
.workspace-profile { padding: 22px 25px 0; border: 1px solid #e0e7dc; border-radius: 14px; background: linear-gradient(115deg, #f1f5ec, #fbfcf8 72%); }
.workspace-identity-row { display: flex; align-items: center; gap: 20px; }
.workspace-avatar { width: 80px; height: 80px; min-width: 80px; margin-top: 0; border: 3px solid white; font-size: 28px; }
.workspace-avatar small { font-size: 9px; padding: 5px 0; }
.workspace-identity { flex: 1; min-width: 0; }
.workspace-caption { font-size: 10px; color: #85967b; letter-spacing: 1px; }
.workspace-identity h1 { font-size: 25px; line-height: 1.3; margin: 6px 0 7px; overflow-wrap: anywhere; }
.workspace-identity p { color: #7c8b73; font-size: 12px; line-height: 1.8; margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; }
.workspace-actions { flex-shrink: 0; margin: 0; }
.workspace-actions .el-button { font-size: 12px; }
.workspace-summary { display: flex; align-items: center; justify-content: space-between; gap: 20px; margin-top: 19px; padding: 15px 0; border-top: 1px solid #e1e8dc; }
.workspace-metrics { display: flex; align-items: center; gap: 27px; margin: 0; }
.workspace-metrics > div { display: flex; align-items: baseline; gap: 9px; }
.workspace-metrics dt { color: #87927f; font-size: 11px; }
.workspace-metrics dd { margin: 0; color: #3d6146; font-size: 20px; font-weight: 600; }
.workspace-profile-meta { display: flex; gap: 18px; color: #96a18c; font-size: 10px; }
.workspace-relationship { color: #62966f; }
.workspace-edit { padding: 0 0 20px; border-top: 1px solid #e1e8dc; }
.workspace-edit-fields { display: grid; grid-template-columns: minmax(170px, .6fr) minmax(0, 1.4fr); gap: 20px; max-width: 850px; }
.workspace-edit-fields label { margin-top: 17px; }
.workspace-edit > .el-button { margin-top: 15px; }
.workspace-library { margin-top: 25px; }
.workspace-library-heading { display: flex; align-items: center; justify-content: space-between; gap: 15px; padding-bottom: 15px; border-bottom: 1px solid #e2e7dd; }
.workspace-library-heading h2 { font-size: 19px; font-weight: 600; margin: 0; }
.workspace-tabs { gap: 6px; }
.workspace-tabs button { padding: 10px 16px; }
.workspace-connection { display: inline-flex; font-size: 10px; }
.workspace-library-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 20px; padding: 20px 0; }
.workspace-library-note { display: flex; gap: 15px; align-items: center; color: #8c9884; font-size: 11px; line-height: 1.8; margin: 0; }
.workspace-library-note strong { color: #607d5a; font-size: 12px; font-weight: 500; white-space: nowrap; }
.workspace-search { width: 335px; flex-shrink: 0; }
.workspace-search-summary { margin: -2px 0 17px; overflow-wrap: anywhere; }
.workspace-search-summary .text-button { flex-shrink: 0; }
.workspace-refresh-note { display: flex; align-items: center; gap: 12px; color: #a18c62; font-size: 11px; margin-bottom: 16px; }
.workspace-gallery { min-height: 280px; }
.workspace-image-grid { gap: 20px; }
.workspace-image-grid .image-open { height: auto; aspect-ratio: 1.35; }
.workspace-image-grid .status-1 { background: #e9f0e4; color: #59815b; }
.workspace-image-grid .status-draft { background: #eeeaf5; color: #85749c; }
.workspace-image-grid .profile-image-description { margin: 10px 0 8px; min-height: 39px; }
.workspace-card-tags { margin: 0 0 12px; height: 23px; }
.workspace-card-note { min-height: 23px; margin-bottom: 12px; padding-top: 4px; font-size: 10px; color: #92a087; }
.workspace-comment-count { margin-left: 12px; }
.workspace-image-grid .draft-edit-link { padding: 0; }
.workspace-empty { min-height: 290px; }
.workspace-empty p { line-height: 1.9; max-width: 450px; }
.workspace-empty-link { color: #176b5a; font-size: 12px; }
@media (max-width: 1100px) {
  .workspace-library-toolbar { align-items: flex-start; }
  .workspace-library-note { flex-wrap: wrap; gap: 2px 12px; }
  .workspace-library-note span { flex-basis: 100%; }
  .workspace-search { width: 300px; }
}
@media (max-width: 780px) {
  .profile-workspace { padding-top: 22px; }
  .workspace-profile { padding: 18px 17px 0; }
  .workspace-identity-row { flex-wrap: wrap; gap: 13px; }
  .workspace-avatar { height: 68px; width: 68px; min-width: 68px; font-size: 24px; }
  .workspace-identity h1 { font-size: 21px; }
  .workspace-identity p { font-size: 11px; }
  .workspace-actions { width: auto; margin-left: auto; }
  .workspace-summary { align-items: flex-start; flex-wrap: wrap; gap: 11px; margin-top: 16px; padding: 13px 0; }
  .workspace-metrics { gap: 22px; }
  .workspace-metrics > div { gap: 7px; }
  .workspace-metrics dd { font-size: 18px; }
  .workspace-profile-meta { flex-wrap: wrap; gap: 8px 16px; }
  .workspace-edit-fields { grid-template-columns: 1fr; gap: 0; }
  .workspace-library { margin-top: 22px; }
  .workspace-library-heading { align-items: center; gap: 8px; padding-bottom: 13px; }
  .workspace-tabs button { font-size: 13px; padding: 10px 11px; }
  .workspace-connection { font-size: 9px; }
  .workspace-library-toolbar { flex-wrap: wrap; gap: 13px; padding: 16px 0; }
  .workspace-library-note { gap: 10px; }
  .workspace-library-note span { flex-basis: auto; }
  .workspace-search { width: 100%; }
  .workspace-image-grid { gap: 14px; }
}
@media (max-width: 480px) {
  .workspace-identity { flex-basis: calc(100% - 85px); }
  .workspace-actions { margin-left: 81px; }
  .workspace-metrics { gap: 18px; }
  .workspace-metrics dt { font-size: 10px; }
  .workspace-library-note { align-items: baseline; gap: 7px; }
  .workspace-library-note span { flex-basis: 100%; }
  .workspace-tabs { gap: 1px; }
  .workspace-tabs button { padding: 9px; }
  .workspace-connection { max-width: 80px; white-space: normal; line-height: 1.6; }
  .workspace-image-grid .profile-image-description { font-size: 10px; min-height: 36px; }
  .workspace-image-grid .card-bottom { flex-wrap: wrap; gap: 8px; font-size: 9px; }
  .workspace-comment-count { margin-left: 7px; }
}
</style>
