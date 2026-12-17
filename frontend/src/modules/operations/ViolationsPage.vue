<script setup lang="ts">
import {computed,onMounted,ref} from 'vue'
import {useRoute} from 'vue-router'
import {api,save,errorText} from '../../api'
import {stamp,time} from '../../model'
const props=defineProps<{admin:boolean}>()
interface Item {
  id:number;reservationNo:string;status:string;appealStatus:string;lastReason:string|null
  roomName:string;seatNo:string;occurredAt:string;startAt:string;endAt:string;checkedInAt:string|null
}
interface HistoryEntry {id:number;action:string;reason:string|null;operatorId:number|null;createdAt:string}
const items=ref<Item[]>([]),history=ref<HistoryEntry[]>([]),note=ref(''),choice=ref('CONFIRM')
const current=ref(0),message=ref(''),error=ref(''),busy=ref(false),ready=ref(false)
const onlyPending=ref(useRoute().query.pending==='1')
const labels:Record<string,string>={
  CANDIDATE:'待核实',CONFIRMED:'已确认',REVOKED:'已撤销',NONE:'未申诉',PENDING:'待复核',
  SUPPLEMENT:'待补充',RESOLVED:'已处理'
}
const actions:Record<string,string>={
  CREATE_CANDIDATE:'生成违约候选',APPEAL:'提交申诉材料',CONFIRM:'确认违约',KEEP:'维持认定',
  REVOKE:'撤销违约',SUPPLEMENT:'退回补充',RETURN_FOR_INFO:'退回补充'
}
const base=props.admin?'admin/violations':'violations'
function allowed(item:Item){
  if(item.status==='REVOKED')return false
  return props.admin?(item.appealStatus==='PENDING'||item.status==='CANDIDATE'&&item.appealStatus==='NONE')
    :['NONE','SUPPLEMENT'].includes(item.appealStatus)
}
const visible=computed(()=>onlyPending.value?items.value.filter(allowed):items.value)
async function load(){
  busy.value=true;error.value='';current.value=0
  try{items.value=await api<Item[]>(props.admin?base:base+'/mine')}
  catch(e){items.value=[];error.value=errorText(e)}finally{busy.value=false}
}
async function details(id:number){
  if(current.value===id){current.value=0;return}
  current.value=id;busy.value=true;error.value='';message.value='';note.value='';choice.value='CONFIRM'
  history.value=[];ready.value=false
  try{history.value=await api<HistoryEntry[]>(base+'/'+id+'/events');ready.value=true}
  catch(e){error.value=errorText(e)}finally{busy.value=false}
}
async function submit(){
  busy.value=true;error.value=''
  try{
    await save(base+'/'+current.value+(props.admin?'/review':'/appeal'),
      props.admin?{decision:choice.value,reason:note.value}:{text:note.value})
    message.value=props.admin?'已保存复核决定':'申诉材料已提交'
    await load()
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
onMounted(load)
</script>
<template>
  <div class="between">
    <label class="check"><input type="checkbox" v-model="onlyPending" :disabled="busy">{{admin?'仅待复核':'仅可申诉或补充'}}</label>
    <button :disabled="busy" @click="load">刷新列表</button>
  </div>
  <p role="status">{{message}}</p><p v-if="error" role="alert">{{error}}</p>
  <p v-if="!busy&&!visible.length&&!error" class="panel empty">没有符合条件的违约记录</p>
  <article v-for="item in visible" :key="item.id" class="panel stack">
    <div class="between"><h2>{{item.roomName}} · {{item.seatNo}}</h2><div class="row">
      <span class="pill" :class="item.status==='REVOKED'?'good':'warn'">{{labels[item.status]}}</span><span class="pill">{{labels[item.appealStatus]}}</span>
    </div></div>
    <div><p>{{stamp(item.startAt)}} – {{time(item.endAt)}} · {{item.checkedInAt?'已签到':'未签到'}}</p>
      <p class="muted">事件时间　{{stamp(item.occurredAt)}}　预约编号　{{item.reservationNo}}</p>
      <p v-if="item.lastReason">最近说明　{{item.lastReason}}</p></div>
    <div class="actions">
      <button :disabled="busy" :aria-expanded="current===item.id" @click="details(item.id)">{{current===item.id?'收起详情':allowed(item)?admin?'查看并复核':item.appealStatus==='SUPPLEMENT'?'补充材料':'提交申诉':'处理历史'}}</button>
      <template v-if="admin">
        <RouterLink :to="'/admin/reservations?reservationNo='+encodeURIComponent(item.reservationNo)">原预约</RouterLink>
        <RouterLink :to="'/admin/audit-logs?targetType=violation&targetId='+item.id">审计日志</RouterLink>
      </template>
    </div>
    <div v-if="current===item.id&&ready" class="stack line">
      <h3>处理历史</h3>
      <ol v-if="history.length" class="timeline">
        <li v-for="event in history" :key="event.id">
          <strong>{{actions[event.action]||event.action}}</strong> <small>{{stamp(event.createdAt,true)}} {{event.operatorId?'· 操作人 #'+event.operatorId:''}}</small>
          <p>{{event.reason}}</p>
        </li>
      </ol>
      <p v-else class="muted">暂无处理事件</p>
      <form v-if="allowed(item)" class="stack" @submit.prevent="submit">
        <label v-if="admin">复核决定<select v-model="choice">
          <option value="CONFIRM">{{item.status==='CANDIDATE'?'确认违约':'维持认定'}}</option>
          <option value="REVOKE">撤销违约</option><option v-if="item.appealStatus==='PENDING'" value="SUPPLEMENT">退回补充</option>
        </select></label>
        <label>{{admin?'复核说明':'申诉说明'}}<textarea v-model.trim="note" maxlength="1000" required></textarea></label>
        <button class="primary" :disabled="busy||!note">{{admin?'提交复核':'提交材料'}}</button>
      </form>
    </div>
  </article>
</template>
