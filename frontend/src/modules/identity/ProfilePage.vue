<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { api } from '../../api'
interface Profile { id:number; name:string; contact:string|null; role:string; account:string }
const profile=ref<Profile>(), contact=ref(''), message=ref(''), pending=ref(false)
onMounted(async () => {
  try { profile.value=await api<Profile>('me'); contact.value=profile.value.contact ?? '' }
  catch(e) { message.value=e instanceof Error?e.message:'读取资料失败' }
})
async function save() {
  pending.value=true
  try { await api('me',{method:'PATCH',body:JSON.stringify({contact:contact.value})}); message.value='联系方式已保存' }
  catch(e) { message.value=e instanceof Error?e.message:'保存失败' }
  finally { pending.value=false }
}
</script>
<template>
  <main class="identity-card"><h1>个人中心</h1>
    <template v-if="profile"><p>{{ profile.name }} · {{ profile.role==='ADMIN'?'管理员':'学生' }}</p><p>账号　{{ profile.account }}</p>
      <form @submit.prevent="save"><label>联系方式<input v-model="contact" maxlength="128"></label><button :disabled="pending">保存联系方式</button></form>
    </template><p role="status">{{ message }}</p>
  </main>
</template>
