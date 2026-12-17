<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {useRoute} from 'vue-router'
import {api,save,errorText} from '../../api'
import {type Booking,bookingLabels,stamp,time,useNow} from '../../model'
const route=useRoute(),admin=route.path.startsWith('/admin/'),now=useNow()
const items=ref<Booking[]>([]),page=ref(1),status=ref(''),account=ref(''),no=ref(String(route.query.reservationNo||''))
const busy=ref(false),msg=ref(''),error=ref('')
let filters=new URLSearchParams()
async function load(next=1,refresh=true){
  busy.value=true;error.value='';msg.value=''
  if(refresh){
    filters=new URLSearchParams()
    if(status.value)filters.set('status',status.value)
    if(admin&&account.value)filters.set('account',account.value)
    if(admin&&no.value)filters.set('reservationNo',no.value)
  }
  filters.set('page',String(next))
  try{
    items.value=await api<Booking[]>((admin?'admin/reservations':'reservations/mine')+'?'+filters)
    page.value=next
  }catch(e){error.value=errorText(e);items.value=[]}finally{busy.value=false}
}
async function cancel(b:Booking){
  if(!confirm('取消 '+b.roomName+' '+b.seatNo+' 的预约？'))return
  busy.value=true
  try{await save('reservations/'+b.id+'/cancel');await load(page.value,false);msg.value='预约已取消'}
  catch(e){error.value=errorText(e)}finally{busy.value=false}
}
onMounted(()=>load())
</script>
<template>
  <form class="panel fields" @submit.prevent="load()">
    <label v-if="admin">账号<input v-model.trim="account"></label>
    <label v-if="admin">预约编号<input v-model.trim="no"></label>
    <label>状态<select v-model="status"><option value="">全部状态</option><option v-for="(label,key) in bookingLabels" :key="key" :value="key">{{label}}</option></select></label>
    <button class="primary" :disabled="busy">查询</button>
  </form>
  <p role="status">{{busy?'正在查询…':msg}}</p><p v-if="error" role="alert">{{error}}</p>
  <section v-if="!busy&&!error&&!items.length" class="empty panel">没有符合条件的预约<RouterLink v-if="!admin" to="/seats">去找座 →</RouterLink></section>
  <article v-for="b in items" :key="b.id" class="panel stack">
    <div class="between"><h2>{{b.roomName}} · {{b.seatNo}}</h2><span :class="['pill',b.status]">{{bookingLabels[b.status]}}</span></div>
    <div><p v-if="admin">账号　{{b.account}}</p><p>{{stamp(b.startAt)}} — {{time(b.endAt)}}</p><small>预约编号　{{b.reservationNo}}</small></div>
    <div class="line between">
      <div>
        <p v-if="b.checkedInAt">{{b.checkInMethod==='MANUAL'?'人工':'现场码'}}签到　{{stamp(b.checkedInAt,true)}}</p>
        <p v-if="b.checkedOutAt">签退　{{stamp(b.checkedOutAt,true)}}</p>
        <p v-if="b.status==='PENDING'||b.status==='NO_SHOW'">签到截止　{{stamp(b.checkinDeadline)}}</p>
        <small v-if="!admin&&b.status==='PENDING'&&Date.parse(b.startAt)-now<=1800000">距开始不足或等于 30 分钟，无法取消</small>
      </div>
      <div class="actions">
        <button v-if="!admin&&b.status==='PENDING'" :disabled="busy||Date.parse(b.startAt)-now<=1800000" @click="cancel(b)">取消预约</button>
        <RouterLink v-if="b.status==='PENDING'||(!admin&&b.status==='IN_USE')" class="btn primary" :to="{path:admin?'/admin/check-in':'/check-in',query:admin?{id:b.id,reservationNo:b.reservationNo}:{id:b.id}}">
          {{admin?'人工签到':b.status==='IN_USE'?'签退':'签到'}}
        </RouterLink>
      </div>
    </div>
  </article>
  <div v-if="page>1||items.length===50" class="actions">
    <button :disabled="busy||page===1" @click="load(page-1,false)">上一页</button>第 {{page}} 页
    <button :disabled="busy||items.length<50" @click="load(page+1,false)">下一页</button>
  </div>
</template>
