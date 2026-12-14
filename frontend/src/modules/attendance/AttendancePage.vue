<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '../../api'
defineProps<{admin:boolean}>()
const route=useRoute()
const reservation=ref(String(route.query.id || '')), room=ref(''), code=ref(''), reason=ref(''), message=ref(''), busy=ref(false)
async function submit(action:'in'|'out'|'issue'|'manual') {
  busy.value=true
  try {
    const id=action==='issue'?room.value:reservation.value
    if(!/^[1-9]\d*$/.test(id)) throw Error('请输入有效的记录 ID')
    const path={in:`reservations/${id}/check-in`,out:`reservations/${id}/check-out`,manual:`admin/reservations/${id}/manual-check-in`,issue:`admin/rooms/${id}/check-in-code`}[action]
    await api(path,{method:action==='issue'?'PUT':'POST',body:action==='out'?undefined:JSON.stringify(action==='manual'?{reason:reason.value}:{code:code.value})})
    message.value={in:'签到成功',out:'签退成功',manual:'已记录人工签到',issue:'签到码已生效，有效期五分钟'}[action]
  } catch(e) { message.value=e instanceof Error?e.message:'请求失败' }
  finally { busy.value=false }
}
</script>
<template><main class="attendance">
<h1>{{ admin?'现场签到管理':'签到与签退' }}</h1>
<form v-if="admin" @submit.prevent="submit('issue')"><h2>房间签到码</h2>
<label>自习室 ID<input v-model="room" inputmode="numeric" required></label>
<label>六位签到码<input v-model="code" pattern="[0-9]{6}" maxlength="6" inputmode="numeric" required></label>
<button :disabled="busy">启用五分钟签到码</button></form>
<form @submit.prevent="submit(admin?'manual':'in')"><label>预约 ID<input v-model="reservation" inputmode="numeric" required></label>
<label v-if="admin">现场核验说明<textarea v-model="reason" maxlength="1000" required /></label>
<label v-else>现场签到码<input v-model="code" pattern="[0-9]{6}" maxlength="6" inputmode="numeric" required></label>
<button :disabled="busy">{{ admin?'确认人工签到':'签到' }}</button>
<button v-if="!admin" type="button" :disabled="busy" @click="submit('out')">签退</button></form>
<p role="status">{{ message }}</p></main></template>
<style scoped>
.attendance{width:min(42rem,94%);margin:2rem auto}.attendance form{background:white;padding:1.4rem;margin:1rem 0;border:1px solid #c3d6cc}.attendance label{display:grid;gap:.35rem;margin:1rem 0}.attendance input,.attendance textarea,button{padding:.6rem;font:inherit}button{margin-right:.6rem}
</style>
