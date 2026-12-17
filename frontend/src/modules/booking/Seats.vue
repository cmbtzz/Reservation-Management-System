<script setup lang="ts">
import {computed,onMounted,ref,watch,nextTick} from 'vue'
import {api,save,errorText,ApiError} from '../../api'
import {type Room,type Seat,type Booking,type Profile,dateAt,roomLabel,tags,time} from '../../model'

const rooms=ref<Room[]>([]),building=ref(0),room=ref(0),seats=ref<Seat[]>([]),selected=ref<Seat>()
const date=ref(dateAt(1)),start=ref('14:00'),end=ref('16:00'),attributes=ref('')
const msg=ref(''),error=ref(''),busy=ref(false),searched=ref(false),eligible=ref(true)
const buildings=computed(()=>Array.from(new Map(rooms.value.map(r=>[r.buildingId,r.buildingName]))))
const choices=computed(()=>rooms.value.filter(r=>!building.value||r.buildingId===building.value))
const current=computed(()=>rooms.value.find(r=>r.id===room.value))
const free=computed(()=>seats.value.filter(s=>s.status==='AVAILABLE').length)
const labels:Record<string,string>={AVAILABLE:'空闲',OCCUPIED:'已预约',MAINTENANCE:'维护中',CLOSED:'未开放'}
const interval=()=>({startAt:date.value+'T'+start.value+':00+08:00',endAt:date.value+'T'+end.value+':00+08:00'})
function clear(){
  seats.value=[];selected.value=undefined;msg.value='';error.value='';searched.value=false
}
watch(building,()=>room.value=choices.value[0]?.id??0)
watch([room,date,start,end,attributes],clear)
async function init(){
  busy.value=true;error.value=''
  try{
    const [all,me]=await Promise.all([api<Room[]>('rooms'),api<Profile>('me')])
    rooms.value=all;room.value=all.find(r=>r.status==='OPEN')?.id??all[0]?.id??0;eligible.value=me.canReserve
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
async function search(){
  clear()
  const period=interval()
  const ms=Date.parse(period.endAt)-Date.parse(period.startAt)
  if(!ms||ms<0||ms>14400000||Date.parse(period.startAt)<=Date.now()){
    error.value='请选择尚未开始的时段，结束须晚于开始，最长 4 小时。';return
  }
  busy.value=true
  try{
    const q=new URLSearchParams(period)
    for(const tag of tags(attributes.value))q.append('attributes',tag)
    const [all,matches]=await Promise.all([api<Room[]>('rooms?'+new URLSearchParams(period)),api<Seat[]>('rooms/'+room.value+'/seats?'+q)])
    rooms.value=all;seats.value=matches;searched.value=true
    if(!current.value?.openForSlot)msg.value='该时段未开放，请调整时间或改选其他自习室。'
    else if(!matches.length)msg.value='没有匹配的座位，请调整筛选条件。'
    else if(!free.value)msg.value='该时段没有空闲座位。'
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
async function switchRoom(id:number){
  room.value=id
  await nextTick()
  await search()
}
async function book(){
  if(!selected.value||busy.value)return
  busy.value=true;error.value=''
  try{
    const b=await save<Booking>('reservations',{seatId:selected.value.id,...interval()})
    clear()
    msg.value='预约成功，预约编号 '+b.reservationNo+'。请在 '+time(b.startAt)+' 至 '+time(b.checkinDeadline)+' 前签到。'
  }catch(e){
    if(e instanceof ApiError && e.code==='CREDIT_SUSPENDED')eligible.value=false
    if(e instanceof ApiError && ['SEAT_CONFLICT','ROOM_CLOSED'].includes(e.code))await search()
    error.value=errorText(e)
  }finally{busy.value=false}
}
onMounted(init)
</script>
<template>
  <p v-if="!eligible" class="notice">预约资格暂停中。<RouterLink to="/violations">查看违约记录</RouterLink></p>
  <form class="panel stack" @submit.prevent="search">
    <div class="fields">
      <label>楼栋<select v-model="building" :disabled="busy"><option :value="0">全部楼栋</option><option v-for="[id,name] in buildings" :key="id" :value="id">{{name}}</option></select></label>
      <label>自习室<select v-model="room" :disabled="busy"><option v-for="r in choices" :key="r.id" :value="r.id">{{roomLabel(r)}}{{r.status==='CLOSED'?' · 闭馆':''}}</option></select></label>
      <label>座位属性<input v-model.trim="attributes" maxlength="300" placeholder="如 靠窗,电源" :disabled="busy"></label>
    </div>
    <div class="fields">
      <label>日期<input type="date" v-model="date" required :min="dateAt()" :max="dateAt(7)" :disabled="busy"></label>
      <div class="pair"><label>开始<input type="time" v-model="start" required :disabled="busy"></label><label>结束<input type="time" v-model="end" required :disabled="busy"></label></div>
      <button class="primary" :disabled="busy||!room">查询座位</button>
    </div>
    <p v-if="current" class="muted">{{current.location?current.location+' · ':''}}共 {{current.capacity}} 座 · 可预约今天起 7 天内的时段，每次最长 4 小时</p>
    <div v-else-if="!busy" class="empty">暂无自习室，请联系管理员添加场地。<button type="button" @click="init">重新加载</button></div>
  </form>
  <p v-if="error" role="alert">{{error}}</p>
  <p role="status">{{msg}}</p>
  <div v-if="searched" class="split">
    <section class="panel stack">
      <div class="between"><h2>{{current?.name}} · 座位图</h2><span class="pill good">空闲 {{free}} / {{seats.length}}</span></div>
      <p class="muted">当日开放　{{current?.status==='CLOSED'?'闭馆':current?.openingHours?.map(h=>h.startTime.slice(0,5)+'–'+h.endTime.slice(0,5)).join('、')||'暂无开放时段'}}</p>
      <div v-if="!current?.openForSlot" class="row">
        <button v-for="r in choices.filter(x=>x.openForSlot)" :key="r.id" @click="switchRoom(r.id)">改选 {{r.name}}</button>
      </div>
      <div class="seatgrid">
        <button v-for="s in seats" :key="s.id" :disabled="busy||s.status!=='AVAILABLE'||!eligible" :class="s.status" :aria-label="s.seatNo+' · '+labels[s.status]" :aria-pressed="selected?.id===s.id" @click="selected=s">
          <strong>{{s.seatNo}}</strong>{{selected?.id===s.id?'已选':labels[s.status]}}<span v-if="s.attributes?.length">{{s.attributes.join(' · ')}}</span>
        </button>
      </div>
    </section>
    <section class="panel stack summary" :class="{chosen:selected}">
      <h2>预约确认</h2>
      <template v-if="selected">
        <div><h3>{{current?.name}} · {{selected.seatNo}}</h3><small>{{selected.attributes?.join(' · ')}}</small></div>
        <p>{{date}}　{{start}} – {{end}}</p>
        <small>开始前超过 30 分钟可取消。请在开始后 15 分钟内签到，短时预约须在结束前签到。</small>
        <div class="row"><button @click="selected=undefined" :disabled="busy">重选</button><button class="primary" :disabled="busy" @click="book">确认预约</button></div>
      </template>
      <p v-else class="muted">选择空闲座位后，在这里确认预约。</p>
    </section>
  </div>
  <RouterLink to="/reservations">查看我的预约</RouterLink>
</template>
