<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { api, setSessionToken } from '../../api'
const router = useRouter(), route = useRoute()
const register = computed(() => route.path === '/register')
const account = ref(''), password = ref(''), name = ref(''), message = ref(''), pending = ref(false)
async function submit() {
  if (pending.value) return
  pending.value = true
  message.value = ''
  try {
    if (register.value) {
      await api('auth/register', { method: 'POST', body: JSON.stringify({ account: account.value, password: password.value, name: name.value }) })
    }
    const session = await api<{token:string; role:string}>('auth/login', { method: 'POST', body: JSON.stringify({account:account.value,password:password.value}) })
    sessionStorage.setItem('rms.role',session.role)
    setSessionToken(session.token)
    await router.replace('/me')
  } catch (e) { message.value = e instanceof Error ? e.message : '提交失败，请重试' }
  finally { pending.value = false }
}
</script>
<template>
  <main class="identity-card">
    <h1>{{ register ? '学生注册' : '登录' }}</h1>
    <form @submit.prevent="submit">
      <label>账号<input v-model.trim="account" required maxlength="64" autocomplete="username"></label>
      <label v-if="register">姓名<input v-model.trim="name" required maxlength="80" autocomplete="name"></label>
      <label>密码<input v-model="password" required type="password" :minlength="register ? 8 : 1" maxlength="72" :autocomplete="register ? 'new-password' : 'current-password'"></label>
      <p v-if="register">密码至少 8 个字符，最多 72 字节。</p>
      <p role="alert" v-if="message">{{ message }}</p>
      <button :disabled="pending">{{ register ? '注册并登录' : '登录' }}</button>
    </form>
    <RouterLink :to="register ? '/login' : '/register'">{{ register ? '已有账号，去登录' : '注册学生账号' }}</RouterLink>
  </main>
</template>
