<script setup lang="ts">
import {computed,onMounted,ref,watch} from 'vue'
import {useRoute} from 'vue-router'
import {api,save,errorText} from '../../api'
import {type Room,type Booking,stamp,time,roomLabel,bookingLabels,useNow} from '../../model'
const {admin}=defineProps<{admin:boolean}>()
const route=useRoute(),now=useNow()
const rooms=ref<Room[]>([]),records=ref<Booking[]>([]),room=ref(0),reservation=ref(Number(route.query.id)||0)
const code=ref(''),reason=ref(''),scheduled=ref(''),message=ref(''),error=ref(''),busy=ref(false)
const validFrom=ref(''),validUntil=ref(''),loading=ref(true)
const selected=computed(()=>records.value.find(b=>b.id===reservation.value))
const windowState=computed(()=>{
  const b=selected.value
  if(!b||b.status!=='PENDING')return ''
  if(now.value<Date.parse(b.startAt))return '尚未到签到时间'
  if(now.value>=Date.parse(b.checkinDeadline))return '签到时间已截止'
  return '当前可签到'
})
const account=ref(''),number=ref(String(route.query.reservationNo||'')),page=ref(1)
const more=ref(false)
let filter=new URLSearchParams()
async function findRecords(next=1,refresh=true){
  reservation.value=0
  message.value=''
  await load(next,refresh)
}
async function load(next=1,refresh=true){
  loading.value=true;error.value=''
  try{
    const base=admin?'admin/reservations':'reservations/mine'
    if(admin){
      rooms.value=await api<Room[]>('rooms')
      room.value ||= Number(route.query.roomId)||rooms.value[0]?.id||0
    }
    const active:Booking[]=[]
    if(admin){
      if(refresh){
        filter=new URLSearchParams({status:'PENDING'})
        if(number.value)filter.set('reservationNo',number.value)
        if(account.value)filter.set('account',account.value)
      }
      filter.set('page',String(next))
      const list=await api<Booking[]>(base+'?'+filter)
      active.push(...list)
      more.value=list.length===50
      page.value=next
    }else{
      for(const status of ['IN_USE','PENDING']){
        for(let p=1;;p++){
          const list=await api<Booking[]>(base+'?status='+status+'&page='+p)
          active.push(...list)
          if(list.length<50)break
        }
      }
    }
    records.value=active.sort((a,b)=>Date.parse(a.startAt)-Date.parse(b.startAt))
    if(reservation.value&&!selected.value)error.value='该预约已不在可操作列表，请重新选择。'
    if(!reservation.value)reservation.value=active.find(b=>b.status==='IN_USE'||(Date.parse(b.startAt)<=now.value&&now.value<Date.parse(b.checkinDeadline)))?.id||active[0]?.id||0
    if(selected.value&&selected.value.id===Number(route.query.id))room.value=selected.value.roomId
  }catch(e){error.value=errorText(e)}finally{loading.value=false}
}
watch(reservation,()=>{reason.value='';if(!admin)code.value=''})
watch(room,()=>{validFrom.value='';validUntil.value='';code.value=''})
async function issue(){
  busy.value=true;message.value='';error.value=''
  try{
    const start=scheduled.value?scheduled.value+':00+08:00':undefined
    if(start&&Date.parse(start)<=Date.now())throw Error('请选择未来的生效时间，或留空立即启用。')
    const range=await save<{validFrom:string;validUntil:string}>('admin/rooms/'+room.value+'/check-in-code',{
      code:code.value,validFrom:start,validUntil:start?new Date(Date.parse(start)+300000).toISOString():undefined
    },'PUT')
    validFrom.value=range.validFrom;validUntil.value=range.validUntil
    message.value='签到码已设置';code.value='';scheduled.value=''
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
async function submit(){
  const b=selected.value
  if(!b||busy.value)return
  const out=b.status==='IN_USE'
  const path=admin?'admin/reservations/'+b.id+'/manual-check-in':'reservations/'+b.id+(out?'/check-out':'/check-in')
  busy.value=true;error.value='';message.value=''
  try{
    const result=await save<Booking>(path,admin?{reason:reason.value}:out?undefined:{code:code.value})
    Object.assign(b,result)
    message.value=(admin?'已记录人工签到':out?'签退成功':'签到成功')+' · '+stamp((out?result.checkedOutAt:result.checkedInAt)!,true)
    reason.value='';code.value=''
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
onMounted(()=>load())
</script>
<template>
  <p v-if="error" role="alert">{{error}}</p>
  <p role="status">{{loading?'正在读取预约…':message}}</p>
  <div class="columns">
    <section class="panel stack">
      <div class="between"><h2>{{admin?'人工核验':'现场履约'}}</h2><button @click="load(page,false)" :disabled="busy||loading">刷新列表</button></div>
      <form v-if="admin" class="stack" @submit.prevent="findRecords()">
        <label>学生账号<input v-model.trim="account" placeholder="全部学生"></label>
        <label>预约编号<input v-model.trim="number" placeholder="全部待签到预约"></label>
        <button :disabled="busy||loading">查找待签到预约</button>
      </form>
      <div v-if="admin&&(page>1||more)" class="row">
        <button type="button" :disabled="page===1||loading||busy" @click="findRecords(page-1,false)">上一页</button>
        第 {{page}} 页
        <button type="button" :disabled="!more||loading||busy" @click="findRecords(page+1,false)">下一页</button>
      </div>
      <form v-if="records.length&&!loading" class="stack" @submit.prevent="submit">
        <label>选择预约<select v-model="reservation" required :disabled="busy">
          <option disabled :value="0">请选择</option>
          <option v-for="b in records" :key="b.id" :value="b.id">{{admin?b.account+' · ':''}}{{b.roomName}} · {{b.seatNo}} · {{stamp(b.startAt)}} · {{bookingLabels[b.status]}}</option>
        </select></label>
        <template v-if="selected">
          <div class="notice"><p>{{stamp(selected.startAt)}} – {{time(selected.endAt)}} · {{bookingLabels[selected.status]}}</p>
            <p v-if="selected.status==='PENDING'">{{windowState}} · {{time(selected.checkinDeadline)}} 截止</p>
            <small>{{selected.reservationNo}}</small>
          </div>
          <template v-if="selected.status==='PENDING'">
            <label v-if="admin">现场核验说明<textarea v-model.trim="reason" maxlength="1000" required placeholder="请先核对学生身份和预约编号"></textarea></label>
            <label v-else>现场签到码<input v-model="code" pattern="[0-9]{6}" inputmode="numeric" maxlength="6" required placeholder="六位数字"></label>
            <button class="primary" :disabled="busy||windowState!=='当前可签到'||(admin&&!reason)">{{admin?'确认人工签到':'签到'}}</button>
          </template>
          <button v-else-if="!admin&&selected.status==='IN_USE'" class="primary" :disabled="busy">签退</button>
        </template>
      </form>
      <p v-else-if="!loading" class="muted">暂无可操作的预约。</p>
      <RouterLink :to="admin?'/admin/reservations':'/reservations'">查看预约记录 →</RouterLink>
    </section>
    <form v-if="admin" class="panel stack" @submit.prevent="issue">
      <div class="between">
        <h2>房间签到码</h2>
        <RouterLink v-if="room" class="btn" :to="'/admin/rooms/'+room+'/door-code'">打开门口签到屏</RouterLink>
      </div>
      <label>自习室<select v-model="room" :disabled="busy" required><option v-for="r in rooms" :value="r.id" :key="r.id">{{roomLabel(r)}}</option></select></label>
      <p class="muted">门口签到屏在本房间有可签到的预约时自动发码。</p>
      <label>六位签到码<input v-model="code" pattern="[0-9]{6}" maxlength="6" inputmode="numeric" required autocomplete="off"></label>
      <label>生效时间（留空立即生效）<input v-model="scheduled" type="datetime-local"></label>
      <p class="muted">每个签到码有效 5 分钟，同一房间的有效期不可重叠。请在提交前记下签到码。</p>
      <button class="primary" :disabled="busy||!room">设置签到码</button>
      <p v-if="validUntil" class="notice">{{now<Date.parse(validFrom)?'待生效':now<Date.parse(validUntil)?'生效中':'已失效'}} · {{stamp(validFrom,true)}} 至 {{stamp(validUntil,true)}}</p>
    </form>
    <section v-else class="panel stack"><h2>签到须知</h2><p>到场后输入房间内的六位签到码。预约开始后 15 分钟内有效，短时预约须在结束前签到。</p>
      <p>遇到网络或签到码问题，请在截止前联系现场管理员核验。提前签退将立即释放座位。</p></section>
  </div>
</template>
