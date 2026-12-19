<script setup lang="ts">
import { onUnmounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { request } from '../api'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const mode = ref<'login' | 'register'>('login')
const busy = ref(false)
const sending = ref(false)
const remaining = ref(0)
const form = reactive({ email: '', password: '', nickname: '', code: '' })
let countdown: ReturnType<typeof setInterval> | undefined

function normalizeEmail() { form.email = form.email.trim().toLowerCase(); return form.email }
function validEmail(email: string) {
  return /^(?:[1-9][0-9]{4,11}@qq\.com|[a-z0-9._%+\-]{1,64}@gmail\.com)$/.test(email)
}

async function sendCode() {
  if (sending.value || remaining.value > 0 || busy.value) return
  const email = normalizeEmail()
  if (!validEmail(email)) return void ElMessage.warning('请输入有效的数字 QQ 邮箱或 Gmail 邮箱')
  sending.value = true
  try {
    await request({ url: '/auth/code', method: 'POST', data: { email } })
    ElMessage.success('验证码已发送，请查收邮箱；未收到时可检查垃圾邮件')
    remaining.value = 60
    countdown = setInterval(() => {
      remaining.value--
      if (!remaining.value) clearInterval(countdown)
    }, 1000)
  } catch { /* The request interceptor displays the error. */ }
  finally { sending.value = false }
}

async function submit() {
  if (busy.value) return
  const email = normalizeEmail()
  if (!validEmail(email)) return void ElMessage.warning('请输入有效的数字 QQ 邮箱或 Gmail 邮箱')
  if (form.password.length < 8 || form.password.length > 64) return void ElMessage.warning('密码需要 8–64 个字符')
  if (mode.value === 'register' && (!form.nickname.trim() || !/^\d{6}$/.test(form.code))) {
    return void ElMessage.warning('请填写昵称和 6 位验证码')
  }
  busy.value = true
  try {
    if (mode.value === 'register') {
      await request({ url: '/auth/register', method: 'POST', data: { ...form, email, nickname: form.nickname.trim(), code: form.code.trim() } })
      mode.value = 'login'
      form.code = ''
      ElMessage.success('注册成功，请登录')
    } else {
      await auth.login(email, form.password)
      form.password = ''
    }
  } catch { /* Keep the entered form for correction. */ }
  finally { busy.value = false }
}
onUnmounted(() => clearInterval(countdown))
</script>

<template>
  <section class="auth-layout">
    <div class="auth-story">
      <p class="eyebrow"><span class="small-star">✦</span> YOUR VISUAL INSPIRATION</p>
      <h1>让灵感，<br /><em>被看见。</em></h1>
      <p class="intro">收藏眼中的美好，发现图片背后的故事。<br />让 AI 为你整理，让灵感与更多人相遇。</p>
      <div class="artwork" role="img" aria-label="山峦、落日与图片标签的抽象插画">
        <div class="art-orbit"></div>
        <div class="art-photo photo-back"><div class="art-sun"></div><div class="art-mountain"></div></div>
        <div class="art-photo photo-front"><div class="art-moon"></div><div class="art-hill"></div><div class="art-hill second"></div></div>
        <div class="art-label"><span>✦</span> 看见 · 理解 · 连接</div>
        <div class="art-tag tag-a"># 自然的形状</div><div class="art-tag tag-b"># 日落时分</div>
      </div>
      <div class="story-foot"><span>01 / 上传美好</span><span>02 / AI 理解</span><span>03 / 分享灵感</span></div>
    </div>
    <div class="auth-card">
      <span class="mini-label">WELCOME TO PICMIND</span>
      <h2>{{ mode === 'login' ? '欢迎回来' : '开启你的灵感图库' }}</h2>
      <p class="muted">{{ mode === 'login' ? '使用 QQ 邮箱或 Gmail 登录，继续发现与收藏。' : '使用 QQ 邮箱或 Gmail，和美好不期而遇。' }}</p>
      <div class="auth-switch" aria-label="选择登录或注册">
        <button :class="{ active: mode === 'login' }" @click="mode = 'login'">登录</button>
        <button :class="{ active: mode === 'register' }" @click="mode = 'register'">注册</button>
      </div>
      <form @submit.prevent="submit">
        <label for="email">QQ 邮箱 / Gmail</label>
        <el-input id="email" v-model="form.email" type="email" placeholder="QQ 号码@qq.com 或 name@gmail.com" autocomplete="email" maxlength="100" size="large" @blur="normalizeEmail" />
        <template v-if="mode === 'register'">
          <label for="nickname">昵称</label>
          <el-input id="nickname" v-model="form.nickname" placeholder="大家该如何称呼你" maxlength="40" autocomplete="nickname" size="large" />
          <label for="code">邮箱验证码</label>
          <div class="code-row">
            <el-input id="code" v-model="form.code" placeholder="6 位验证码" maxlength="6" inputmode="numeric" autocomplete="one-time-code" size="large" />
            <el-button :loading="sending" :disabled="remaining > 0" size="large" @click="sendCode">{{ remaining ? `${remaining}s` : '获取验证码' }}</el-button>
          </div>
        </template>
        <label for="password">密码</label>
        <el-input id="password" v-model="form.password" type="password" show-password placeholder="8–64 个字符" :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" maxlength="64" size="large" />
        <el-button native-type="submit" type="primary" size="large" :loading="busy" class="full-width submit-button">{{ mode === 'login' ? '进入 PicMind' : '创建账号' }} <span class="button-arrow">↗</span></el-button>
      </form>
      <p class="auth-note">{{ mode === 'login' ? '每一张图片，都是新灵感的开始。' : '验证码 5 分钟内有效，请勿向他人透露。' }}</p>
    </div>
  </section>
</template>
