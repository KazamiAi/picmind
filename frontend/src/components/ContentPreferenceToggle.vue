<script setup lang="ts">
import { ref } from 'vue'
import { ElMessageBox, ElSwitch } from 'element-plus'
import 'element-plus/es/components/switch/style/css'
import { useAuthStore } from '../stores/auth'
import { useContentPreferencesStore } from '../stores/contentPreferences'

withDefaults(defineProps<{ variant?: 'header' | 'gallery' }>(), { variant: 'header' })

const auth = useAuthStore()
const preferences = useContentPreferencesStore()
const confirming = ref(false)

async function change(value: string | number | boolean) {
  const enabled = value === true
  if (confirming.value || preferences.saving || !preferences.ready || enabled === preferences.showRestricted) return
  if (!enabled) { await preferences.update(false, false); return }
  const userId = auth.user?.id
  const revision = preferences.revision
  confirming.value = true
  try {
    await ElMessageBox.confirm('开启后将显示已分级为限制级的内容，可能包含成人主题或较强烈的画面。请确认你已年满 18 周岁，并愿意浏览这些内容。明确违规的内容仍不会公开。', '显示限制级内容', {
      confirmButtonText: '我已满 18 岁，开启', cancelButtonText: '保持关闭', type: 'warning',
      closeOnClickModal: false, distinguishCancelAndClose: true,
    })
    if (auth.user?.id === userId && preferences.revision === revision && preferences.ready) await preferences.update(true, true)
  } catch { /* Dismissing the confirmation keeps the switch off and sends no update. */ }
  finally { confirming.value = false }
}
</script>

<template>
  <div class="content-preference" :class="{ 'content-preference--gallery': variant === 'gallery' }" :title="preferences.showRestricted ? '已开启限制级内容展示，可随时关闭' : '限制级内容默认隐藏，开启需要确认年满 18 岁'">
    <span v-if="variant === 'gallery'">显示限制级内容 <small>18+ · {{ preferences.showRestricted && preferences.ready ? '已开启' : '默认隐藏' }}</small></span>
    <span v-else>限制级 <small>18+</small></span>
    <el-switch :model-value="preferences.showRestricted && preferences.ready" :disabled="!preferences.ready || preferences.saving || confirming" :loading="preferences.loading || preferences.saving" aria-label="显示限制级内容" @change="change" />
  </div>
</template>

<style scoped>
.content-preference { display: flex; align-items: center; gap: 7px; padding-right: 12px; border-right: 1px solid #e0e6dc; color: #75806c; white-space: nowrap; font-size: 11px; }
.content-preference > span { display: grid; gap: 1px; }
.content-preference small { font-size: 9px; color: #a19077; }
.content-preference--gallery { justify-content: space-between; gap: 24px; min-width: 218px; padding: 13px 17px; border: 1px solid #e8dece; border-radius: 12px; background: #faf7ef; color: #665d4e; font-size: 12px; }
.content-preference--gallery > span { gap: 4px; font-weight: 600; }
.content-preference--gallery small { font-size: 10px; color: #9a8b74; font-weight: 400; }
@media (max-width: 480px) { .content-preference { padding-right: 7px; gap: 4px; font-size: 10px; } }
@media (max-width: 480px) { .content-preference--gallery { width: 100%; padding: 12px 15px; gap: 20px; font-size: 12px; } }
</style>
