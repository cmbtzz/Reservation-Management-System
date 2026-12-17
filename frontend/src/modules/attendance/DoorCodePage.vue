<script setup lang="ts">
import {computed, onMounted, onUnmounted, ref} from 'vue'
import {useRoute} from 'vue-router'
import {api, ApiError, errorText} from '../../api'
import {roomLabel, type Room, useNow} from '../../model'

interface DoorCode {
  status: 'WAITING' | 'MANUAL' | 'ACTIVE'
  code: string | null
  validUntil: string | null
  serverTime: string
}

const id=Number(useRoute().params.id)
const title=ref('自习室 '+id)
const state=ref<DoorCode['status']>('WAITING')
const code=ref<string|null>(null)
const expiresAt=ref(0)
const error=ref('')
const fullscreenError=ref('')
const signedOut=ref(false)
const now=useNow()
const remaining=computed(()=>Math.max(0,Math.ceil((expiresAt.value-now.value)/1000)))
let timer:number|undefined
let stopped=false

async function refresh() {
  const requestedAt=Date.now()
  try {
    const result=await api<DoorCode>('admin/rooms/'+id+'/door-code',{
      method:'POST', signal:AbortSignal.timeout(5000), cache:'no-store'
    })
    if(stopped) return
    state.value=result.status
    code.value=result.code
    expiresAt.value=result.validUntil
      ? requestedAt+Date.parse(result.validUntil)-Date.parse(result.serverTime)
      : 0
    error.value=''
  } catch(e) {
    if(stopped) return
    code.value=null
    if(e instanceof ApiError && e.status===401) signedOut.value=true
    error.value=signedOut.value?'管理员会话已过期，请重新登录。':errorText(e)
  } finally {
    if(!stopped && !signedOut.value) timer=window.setTimeout(refresh,2500)
  }
}

async function toggleFullscreen() {
  try {
    if(document.fullscreenElement) await document.exitFullscreen()
    else await document.documentElement.requestFullscreen()
    fullscreenError.value=''
  } catch {
    fullscreenError.value='此浏览器无法切换全屏。'
  }
}

onMounted(()=>{
  api<Room[]>('rooms').then(rooms=>{
    const room=rooms.find(item=>item.id===id)
    if(room && !stopped) title.value=roomLabel(room)
  }).catch(()=>{})
  void refresh()
})
onUnmounted(()=>{
  stopped=true
  window.clearTimeout(timer)
})
</script>

<template>
  <main class="door-display">
    <header>
      <RouterLink to="/admin/check-in">返回现场签到</RouterLink>
      <button type="button" @click="toggleFullscreen">切换全屏</button>
    </header>
    <section class="door-content" aria-live="polite">
      <h1>{{title}}</h1>
      <h2>到场签到码</h2>
      <template v-if="error">
        <p role="alert">{{error}}</p>
        <RouterLink v-if="signedOut" to="/login">重新登录</RouterLink>
      </template>
      <template v-else-if="code && remaining>0">
        <p class="digits" data-testid="door-code">{{code}}</p>
        <p>请在「签到签退」输入这六位数字。</p>
        <p aria-live="off">当前码还有 {{remaining}} 秒失效</p>
      </template>
      <p v-else-if="state==='MANUAL'">该房间已安排手动签到码，请向现场管理员获取。</p>
      <p v-else-if="state==='ACTIVE'">正在更新签到码…</p>
      <p v-else>等待预约开始。房间有可签到的预约时，这里会自动显示数字码。</p>
      <p v-if="fullscreenError" role="status">{{fullscreenError}}</p>
    </section>
  </main>
</template>

<style scoped>
.door-display {min-height:100dvh;padding:clamp(1rem,4vw,3rem);background:#102d34;color:#f5fbf8;display:grid;grid-template-rows:auto 1fr;gap:1rem}
header {display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:1rem}
header a,.door-content a {color:#dcfcf0}
.door-content {display:grid;place-content:center;justify-items:center;text-align:center;gap:0.8rem;min-width:0}
h1 {font-size:clamp(1.4rem,4vw,2.5rem)}
h2 {font-size:clamp(1.1rem,2.6vw,1.65rem);color:#bbdbd9}
.digits {font-size:clamp(2.3rem,13vw,10rem);font-variant-numeric:tabular-nums;font-weight:700;letter-spacing:0.12em;color:#b9f8d9;line-height:1.15}
</style>
