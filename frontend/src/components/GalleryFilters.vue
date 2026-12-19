<script setup lang="ts">
import { computed } from 'vue'
import ContentPreferenceToggle from './ContentPreferenceToggle.vue'
import { defaultGalleryFilters, type GalleryFilters } from '../galleryFilters'
import { useContentPreferencesStore } from '../stores/contentPreferences'

const props = defineProps<{
  modelValue: GalleryFilters
  query: string
  appliedQuery: string
  total: number
  loading: boolean
}>()
const emit = defineEmits<{
  'update:modelValue': [value: GalleryFilters]
  'update:query': [value: string]
  search: []
  reset: []
  'clear-search': []
}>()
const preferences = useContentPreferencesStore()
const defaults = defaultGalleryFilters()
const sorts: { value: GalleryFilters['sort']; label: string }[] = [
  { value: 'latest', label: '最新上传' },
  { value: 'popular', label: '最多点赞' },
  { value: 'discussed', label: '最多评论' },
]
const periods: { value: GalleryFilters['period']; label: string }[] = [
  { value: 'all', label: '不限时间' }, { value: 'day', label: '近 24 小时' },
  { value: 'week', label: '近 7 天' }, { value: 'month', label: '近 30 天' },
]
const orientations: { value: GalleryFilters['orientation']; label: string }[] = [
  { value: 'all', label: '不限方向' }, { value: 'landscape', label: '横图' },
  { value: 'portrait', label: '竖图' }, { value: 'square', label: '方图' },
]
const explanations: { value: GalleryFilters['explanation']; label: string }[] = [
  { value: 'all', label: '全部作品' }, { value: 'with', label: '有 AI 解释' }, { value: 'without', label: '无 AI 解释' },
]
const ratings: { value: GalleryFilters['rating']; label: string }[] = [
  { value: 'all', label: '全部可见' }, { value: 'general', label: '全年龄' }, { value: 'restricted', label: '仅限制级' },
]
const restrictedEnabled = computed(() => preferences.ready && preferences.showRestricted)
const conditionChips = computed(() => {
  const result: { key: keyof GalleryFilters; label: string }[] = []
  const groups = [
    { key: 'sort' as const, options: sorts }, { key: 'rating' as const, options: ratings },
    { key: 'period' as const, options: periods }, { key: 'orientation' as const, options: orientations },
    { key: 'explanation' as const, options: explanations },
  ]
  for (const group of groups) {
    if (props.modelValue[group.key] !== defaults[group.key]) {
      const label = group.options.find(option => option.value === props.modelValue[group.key])?.label
      if (label) result.push({ key: group.key, label })
    }
  }
  return result
})
const hasConditions = computed(() => Boolean(props.appliedQuery || conditionChips.value.length))

function setFilter<K extends keyof GalleryFilters>(key: K, value: GalleryFilters[K]) {
  emit('update:modelValue', { ...props.modelValue, [key]: value })
}
function selectFilter(key: 'period' | 'orientation' | 'explanation', event: Event) {
  const value = (event.target as HTMLSelectElement).value
  emit('update:modelValue', { ...props.modelValue, [key]: value })
}
function updateQuery(event: Event) {
  emit('update:query', (event.target as HTMLInputElement).value)
}
</script>

<template>
  <section class="gallery-filters" aria-label="寻找图片与筛选">
    <form class="discovery-search" role="search" @submit.prevent="emit('search')">
      <svg class="search-mark" width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true"><circle cx="10.7" cy="10.7" r="6.7" stroke="currentColor" stroke-width="1.7" /><path d="m16 16 4.4 4.4" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" /></svg>
      <input :value="query" maxlength="100" aria-label="搜索标题、图片介绍或标签" placeholder="搜索标题、图片介绍或标签，寻找你的下一份灵感" type="search" @input="updateQuery" />
      <button class="search-submit" type="submit" :disabled="loading">{{ loading ? '搜索中…' : '搜索作品' }}<span aria-hidden="true">↗</span></button>
    </form>

    <div class="browse-controls">
      <div class="discovery-sorts" role="group" aria-label="作品排序">
        <button v-for="sort in sorts" :key="sort.value" type="button" :class="{ selected: modelValue.sort === sort.value }" :aria-pressed="modelValue.sort === sort.value" @click="setFilter('sort', sort.value)">{{ sort.label }}</button>
      </div>
      <span class="search-scope">在已公开的作品中发现灵感</span>
    </div>

    <div class="filter-options">
      <div class="select-filters" role="group" aria-label="作品条件筛选">
        <label class="filter-select"><span>AI 解释</span><select :value="modelValue.explanation" @change="selectFilter('explanation', $event)"><option v-for="option in explanations" :key="option.value" :value="option.value">{{ option.label }}</option></select><span class="select-chevron" aria-hidden="true">⌄</span></label>
        <label class="filter-select"><span>上传时间</span><select :value="modelValue.period" @change="selectFilter('period', $event)"><option v-for="option in periods" :key="option.value" :value="option.value">{{ option.label }}</option></select><span class="select-chevron" aria-hidden="true">⌄</span></label>
        <label class="filter-select"><span>图片方向</span><select :value="modelValue.orientation" @change="selectFilter('orientation', $event)"><option v-for="option in orientations" :key="option.value" :value="option.value">{{ option.label }}</option></select><span class="select-chevron" aria-hidden="true">⌄</span></label>
      </div>
      <div class="content-settings">
        <div class="rating-filter">
          <span class="filter-label" id="gallery-rating-label">内容分级</span>
          <div class="rating-options" role="group" aria-labelledby="gallery-rating-label">
            <button v-for="rating in ratings" :key="rating.value" type="button" :class="{ selected: modelValue.rating === rating.value }" :aria-pressed="modelValue.rating === rating.value" :disabled="rating.value === 'restricted' && !restrictedEnabled" :aria-describedby="rating.value === 'restricted' && !restrictedEnabled ? 'restricted-filter-hint' : undefined" @click="setFilter('rating', rating.value)">{{ rating.label }}<span v-if="rating.value === 'restricted'" class="rating-age">18+</span></button>
          </div>
        </div>

        <div class="visibility-setting">
          <ContentPreferenceToggle variant="gallery" />
          <p v-if="!restrictedEnabled" id="restricted-filter-hint">限制级内容已隐藏，开启开关后可筛选。</p>
          <p v-else>已开启限制级内容，可随时关闭。</p>
        </div>
      </div>
    </div>

    <div class="filter-results">
      <p class="result-count" role="status" aria-live="polite"><template v-if="loading">正在更新作品<span class="loading-dot">…</span></template><template v-else>找到 <strong>{{ total.toLocaleString() }}</strong> 件作品</template></p>
      <div v-if="hasConditions" class="active-conditions" aria-label="当前筛选条件">
        <button v-if="appliedQuery" type="button" class="condition-chip keyword-chip" :aria-label="`清除搜索：${appliedQuery}`" @click="emit('clear-search')"><span>“{{ appliedQuery }}”</span><span aria-hidden="true">×</span></button>
        <button v-for="chip in conditionChips" :key="chip.key" type="button" class="condition-chip" :aria-label="`移除筛选：${chip.label}`" @click="setFilter(chip.key, defaults[chip.key])"><span>{{ chip.label }}</span><span aria-hidden="true">×</span></button>
      </div>
      <button class="reset-filters" type="button" :disabled="!hasConditions && !query" @click="emit('reset')"><span aria-hidden="true">↺</span>重置全部条件</button>
    </div>
  </section>
</template>

<style scoped>
.gallery-filters { margin-bottom: 24px; }
.discovery-search { display: flex; align-items: center; gap: 15px; width: 100%; padding: 7px 7px 7px 21px; border: 1px solid #dce5d8; border-radius: 14px; background: #fff; box-shadow: 0 4px 16px #20332d03; transition: border-color .2s, box-shadow .2s; }
.discovery-search:focus-within { border-color: #81ac98; box-shadow: 0 0 0 3px #176b5a0a; }
.search-mark { color: #879b86; flex-shrink: 0; }
.discovery-search input { min-width: 0; width: 100%; border: 0; outline: 0; background: transparent; color: #263f34; font-size: 13px; padding: 11px 0; }
.discovery-search input::placeholder { color: #97a28f; }
.search-submit { display: inline-flex; align-items: center; justify-content: center; gap: 26px; flex-shrink: 0; padding: 13px 21px; border: 0; border-radius: 9px; background: #176b5a; color: #fff; font-size: 12px; transition: background .2s; }
.search-submit:hover { background: #105344; }
.search-submit:disabled { opacity: .65; }
.search-submit > span { font-size: 17px; line-height: 1; }
.browse-controls { display: flex; align-items: center; justify-content: space-between; gap: 20px; padding-top: 21px; border-bottom: 1px solid #e0e7db; }
.discovery-sorts { display: flex; gap: 26px; }
.discovery-sorts button { position: relative; padding: 10px 2px 17px; border: 0; background: transparent; color: #8a9583; font-size: 13px; }
.discovery-sorts button.selected { color: #176b5a; font-weight: 650; }
.discovery-sorts button.selected::after { content: ''; position: absolute; bottom: -1px; left: 0; right: 0; height: 3px; border-radius: 3px 3px 0 0; background: #176b5a; }
.search-scope { color: #99a28f; font-size: 10px; padding-bottom: 7px; }
.filter-options { min-width: 0; display: flex; flex-direction: column; gap: 18px; padding: 22px 0 19px; }
.content-settings { min-width: 0; display: flex; align-items: flex-start; justify-content: space-between; gap: 30px; }
.rating-filter { display: flex; align-items: center; gap: 18px; }
.filter-label { flex-shrink: 0; color: #75846e; font-size: 11px; }
.rating-options { display: flex; flex-wrap: wrap; gap: 7px; }
.rating-options button { display: flex; align-items: center; gap: 5px; padding: 7px 13px; border: 1px solid transparent; border-radius: 7px; background: transparent; color: #7d8b73; font-size: 11px; transition: background .15s, color .15s; }
.rating-options button:hover:enabled { background: #eef3e8; }
.rating-options button.selected { background: #e8f0e2; color: #176b5a; border-color: #dce7d5; font-weight: 600; }
.rating-options button:disabled { color: #a5aa9c; background: #f0f2eb; }
.rating-age { font-size: 8px; font-weight: 600; opacity: .75; }
.select-filters { min-width: 0; max-width: 100%; display: flex; flex-wrap: nowrap; gap: 10px; overflow-x: auto; padding: 2px 2px 4px; scrollbar-width: thin; }
.filter-select { position: relative; display: flex; flex-shrink: 0; align-items: center; gap: 11px; margin: 0; border: 1px solid #e0e6d9; border-radius: 8px; background: #fff; padding-left: 12px; color: #88947f; font-size: 10px; }
.filter-select > span:first-child { flex-shrink: 0; pointer-events: none; }
.filter-select select { min-width: 113px; appearance: none; -webkit-appearance: none; padding: 11px 29px 11px 0; border: 0; border-radius: 8px; background: transparent; color: #50634c; font: inherit; font-size: 11px; cursor: pointer; }
.filter-select select:focus-visible { outline: 2px solid #84b3a5; outline-offset: 2px; }
.select-chevron { position: absolute; right: 12px; top: 9px; color: #87997b; font-size: 14px; pointer-events: none; }
.visibility-setting { flex-shrink: 0; padding-top: 1px; }
.visibility-setting p { margin: 8px 0 0; color: #9c9b88; font-size: 9px; line-height: 1.6; text-align: right; }
.filter-results { min-height: 46px; display: flex; align-items: center; flex-wrap: wrap; gap: 12px; border-top: 1px solid #e5eadf; padding-top: 14px; }
.result-count { flex-shrink: 0; margin: 0; color: #89967f; font-size: 11px; }
.result-count strong { color: #425e44; font-size: 13px; font-weight: 600; padding: 0 3px; }
.active-conditions { display: flex; align-items: center; gap: 6px; flex: 1; flex-wrap: wrap; min-width: 0; }
.condition-chip { display: inline-flex; align-items: center; gap: 9px; max-width: 240px; border: 1px solid #dde8d5; border-radius: 6px; background: #eff4e9; color: #628357; padding: 5px 8px; font-size: 10px; }
.condition-chip > span:first-child { min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.condition-chip > span:last-child { font-size: 13px; line-height: 1; }
.keyword-chip { color: #176b5a; background: #eaf2ea; }
.reset-filters { flex-shrink: 0; display: inline-flex; align-items: center; gap: 5px; margin-left: auto; padding: 5px 0 5px 8px; border: 0; background: transparent; color: #7e9473; font-size: 10px; }
.reset-filters > span { font-size: 15px; }
.reset-filters:disabled { color: #b0b7a8; }
@media (max-width: 1100px) {
  .content-settings { gap: 18px; }
  .select-filters { gap: 7px; }
  .filter-select { gap: 7px; padding-left: 9px; }
  .filter-select select { min-width: 100px; }
}
@media (max-width: 800px) {
  .content-settings { flex-wrap: wrap; gap: 17px; }
  .visibility-setting { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; width: 100%; }
  .visibility-setting p { margin: 0; text-align: left; }
  .search-scope { display: none; }
}
@media (max-width: 480px) {
  .gallery-filters { margin-bottom: 20px; }
  .discovery-search { gap: 9px; padding: 6px 6px 6px 13px; border-radius: 11px; }
  .discovery-search input { font-size: 12px; }
  .search-submit { gap: 0; padding: 12px 14px; font-size: 11px; }
  .search-submit > span { display: none; }
  .discovery-sorts { gap: 25px; }
  .discovery-sorts button { font-size: 12px; padding-bottom: 14px; }
  .filter-options { padding-top: 18px; }
  .rating-filter { align-items: flex-start; gap: 11px; }
  .filter-label { padding-top: 8px; font-size: 10px; }
  .rating-options { gap: 2px; }
  .rating-options button { padding: 7px 8px; font-size: 10px; }
  .select-filters { gap: 8px; }
  .filter-select { gap: 7px; padding-left: 9px; }
  .filter-select select { min-width: 96px; padding-right: 23px; font-size: 10px; }
  .select-chevron { right: 8px; }
  .visibility-setting { gap: 7px; }
  .visibility-setting p { padding-left: 2px; }
  .filter-results { gap: 10px; }
  .active-conditions { order: 3; flex-basis: 100%; }
  .condition-chip { max-width: 100%; }
}
</style>
