<script setup lang="ts">
import {computed, nextTick, onMounted, onUnmounted, ref, watch} from 'vue'
import {api, save, errorText, ApiError} from '../../api'
import {type Booking, type Profile, dateAt, roomLabel, time, useNow, stamp} from '../../model'
import RoomTimeline from './RoomTimeline.vue'
import {type DayRoom, type DaySeat, minutes, conflicts, opens, freeCount} from './schedule'

const rooms=ref<DayRoom[]>([]),building=ref(0),room=ref(0),active=ref(0)
const date=ref(dateAt()),start=ref(''),end=ref(''),attributes=ref<string[]>([])
const attributePicker=ref<HTMLElement>(),attributeButton=ref<HTMLButtonElement>(),pickerOpen=ref(false)
const attributeOptions=computed(()=>[...new Set(rooms.value.flatMap(r=>r.seats.flatMap(s=>s.attributes)))])
function closeOutside(event:Event){
  if(!attributePicker.value?.contains(event.target as Node))pickerOpen.value=false
}
function closePicker(){
  pickerOpen.value=false
  attributeButton.value?.focus()
}
const selected=ref<DaySeat>(),inspect=ref<DaySeat>()
const msg=ref(''),error=ref(''),busy=ref(false),eligible=ref(true)
const results=ref<HTMLElement>(),table=ref<HTMLElement>()
const now=useNow()
const today=computed(()=>stamp(now.value).slice(0,10))
function addDays(day:string,n:number){
  return new Date(Date.parse(day+'T00:00:00Z')+n*86400000).toISOString().slice(0,10)
}
const limit=computed(()=>addDays(today.value,7))
const week=computed(()=>{
  const day=date.value||today.value
  const monday=addDays(day,-((new Date(day+'T00:00:00Z').getUTCDay()+6)%7))
  return Array.from({length:7},(_,i)=>addDays(monday,i))
})
const elapsed=computed(()=>date.value===today.value?minutes(stamp(now.value).slice(11))+1:0)
const from=computed(()=>minutes(start.value)),to=computed(()=>minutes(end.value))
const expired=computed(()=>!!start.value&&Date.parse(interval().startAt)<=now.value)
const buildings=computed(()=>Array.from(new Map(rooms.value.map(r=>[r.buildingId,r.buildingName]))))
const choices=computed(()=>rooms.value.filter(r=>!building.value||r.buildingId===building.value))
const visible=computed(()=>{
  const required=attributes.value
  const list=choices.value.filter(r=>!room.value||room.value===r.id)
  if(!required.length)return list
  return list.map(r=>({...r,seats:r.seats.filter(s=>required.every(tag=>s.attributes.includes(tag)))})).filter(r=>r.seats.length)
})
const current=computed(()=>visible.value.find(r=>r.id===active.value))
const isOpen=computed(()=>current.value&&opens(current.value,from.value,to.value))
const free=computed(()=>current.value?freeCount(current.value,from.value,to.value):0)
const seatRows=computed(()=>current.value?.seats.map(seat=>{
  const matches=conflicts(seat,from.value,to.value)
  const state:keyof typeof labels=seat.status==='MAINTENANCE'?'MAINTENANCE':!isOpen.value?'CLOSED':
    matches.some(p=>p.mine)?'MINE':!matches.length?'AVAILABLE':
    matches.some(p=>minutes(p.start)<=from.value&&minutes(p.end)>=to.value)?'OCCUPIED':'PARTIAL'
  return {seat,state,matches}
})??[])
const labels={AVAILABLE:'空闲',MINE:'我的预约',OCCUPIED:'他人已约',PARTIAL:'时段冲突',CLOSED:'未开放',MAINTENANCE:'维护中'}
function interval(){
  return {startAt:date.value+'T'+start.value+':00+08:00',endAt:date.value+'T'+end.value+':00+08:00'}
}
function clearSelection(){
  selected.value=undefined;inspect.value=undefined;active.value=0;msg.value='';error.value=''
}
watch([room,start,end,attributes],clearSelection,{flush:'sync'})
watch(building,()=>{room.value=0;clearSelection()},{flush:'sync'})
watch(date,()=>{clearSelection();void load()},{flush:'sync'})
let request=0
async function load(){
  const seq=++request
  rooms.value=[]
  if(!date.value||date.value<today.value||date.value>limit.value){
    error.value='请选择今天到未来七天内的日期。';busy.value=false;return false
  }
  busy.value=true
  try{
    const [all,me]=await Promise.all([api<DayRoom[]>('rooms/schedule?date='+date.value),api<Profile>('me')])
    if(seq!==request)return false
    rooms.value=all;eligible.value=me.canReserve
    if(attributes.value.some(tag=>!attributeOptions.value.includes(tag))){
      attributes.value=attributes.value.filter(tag=>attributeOptions.value.includes(tag))
    }
    return true
  }catch(e){if(seq===request)error.value=errorText(e);return false}
  finally{if(seq===request)busy.value=false}
}
function reset(){
  building.value=0;room.value=0;start.value='';end.value='';attributes.value=[]
  clearSelection()
  if(date.value===today.value)void load()
  else date.value=today.value
}
function invalid(){
  if(!start.value||!end.value)return '请填写开始和结束时间，或直接在时间表中拖选。'
  if(expired.value)return '开始时间已过，请重新选择未来的时段。'
  if(to.value<=from.value||to.value-from.value>240)return '结束时间须晚于开始时间，每次最多预约 4 小时。'
  return ''
}
function showSeats(id:number){
  active.value=id
  nextTick(()=>results.value?.scrollIntoView({block:'start'}))
}
async function search(){
  clearSelection()
  if(start.value||end.value){
    error.value=invalid()
    if(error.value)return
  }
  if(!await load())return
  if(start.value&&visible.value.length===1)showSeats(visible.value[0].id)
  else if(start.value&&visible.value.length)msg.value='已更新各自习室的可约座位数，点击房间名称查看座位。'
}
function pick(id:number,a:string,b:string){
  if(busy.value)return
  clearSelection();start.value=a;end.value=b
  error.value=invalid()
  if(error.value)table.value?.scrollIntoView({block:'start'})
  else showSeats(id)
}
function openRoom(id:number){
  if(start.value&&end.value)pick(id,start.value,end.value)
  else {room.value=id;msg.value='请在时间表中点击或拖选预约时段。'}
}
function selectSeat(s:DaySeat,available:boolean){
  inspect.value=s;selected.value=available&&eligible.value&&!expired.value?s:undefined
  error.value=''
}
async function book(){
  if(!selected.value||busy.value)return
  error.value=invalid()
  if(error.value)return
  busy.value=true
  try{
    const b=await save<Booking>('reservations',{seatId:selected.value.id,...interval()})
    clearSelection()
    msg.value='预约成功，预约编号 '+b.reservationNo+'。请在 '+time(b.startAt)+' 至 '+time(b.checkinDeadline)+' 前签到。'
    await load()
    table.value?.scrollIntoView({block:'start'})
  }catch(e){
    if(e instanceof ApiError&&e.code==='CREDIT_SUSPENDED')eligible.value=false
    if(e instanceof ApiError&&['SEAT_CONFLICT','ROOM_CLOSED'].includes(e.code)){
      selected.value=undefined;inspect.value=undefined;await load()
    }
    error.value=errorText(e)
  }finally{busy.value=false}
}
onMounted(()=>{
  document.addEventListener('click',closeOutside)
  document.addEventListener('keyup',closeOutside)
  void load()
})
onUnmounted(()=>{
  document.removeEventListener('click',closeOutside)
  document.removeEventListener('keyup',closeOutside)
})
</script>
<template>
  <p v-if="!eligible" class="notice">预约资格暂停中。<RouterLink to="/violations">查看违约记录</RouterLink></p>
  <form class="panel filters" @submit.prevent="search">
    <label>楼栋<select v-model="building" :disabled="busy"><option :value="0">全部楼栋</option><option v-for="[id,name] in buildings" :key="id" :value="id">{{name}}</option></select></label>
    <label class="room-filter">自习室<select v-model="room" :disabled="busy"><option :value="0">全部自习室</option><option v-for="r in choices" :key="r.id" :value="r.id">{{roomLabel(r)}}</option></select></label>
    <div ref="attributePicker" class="attribute-picker" @keydown.esc.prevent="closePicker">
      <label for="seat-attributes">座位属性</label>
      <button id="seat-attributes" type="button" ref="attributeButton" :disabled="busy||!attributeOptions.length"
              :aria-expanded="pickerOpen" aria-controls="seat-attribute-options" @click="pickerOpen=!pickerOpen">
        <span :title="attributes.join('、')">{{attributes.join('、')||'不限属性'}}</span>
        <svg width="14" height="14" viewBox="0 0 16 16" aria-hidden="true"><path d="M4 6l4 4 4-4" fill="none" stroke="currentColor" stroke-width="1.6"/></svg>
      </button>
      <div v-show="pickerOpen" id="seat-attribute-options" role="group" aria-label="座位属性选项">
        <label v-for="tag in attributeOptions" :key="tag" class="check">
          <input type="checkbox" v-model="attributes" :value="tag">{{tag}}
        </label>
        <div class="between">
          <button type="button" @click="attributes=[]">不限属性</button>
          <button type="button" class="primary" @click="closePicker">完成</button>
        </div>
      </div>
    </div>
    <div class="pair">
      <label>开始<input type="time" v-model="start" :disabled="busy"></label>
      <label>结束<input type="time" v-model="end" :disabled="busy"></label>
    </div>
    <div class="actions">
      <button class="primary" :disabled="busy">查询座位</button>
      <button type="button" :disabled="busy" @click="reset">清空条件</button>
    </div>
  </form>
  <div class="schedule" ref="table">
    <p v-if="error&&!current" role="alert">{{error}}</p>
    <p role="status">{{msg}}</p>
    <section class="panel schedule-body">
      <div class="between">
        <h2>自习室时间表 <small>共 {{visible.length}} 间</small></h2>
        <div class="row dates">
          <input type="date" aria-label="日期" v-model="date" required :min="today" :max="limit" :disabled="busy">
          <div class="actions">
            <button :disabled="busy||week[0]<=today" @click="date=addDays(week[0],-1)">上周</button>
            <button :disabled="busy" @click="date=today">今天</button>
            <button :disabled="busy||week[6]>=limit" @click="date=addDays(week[6],1)">下周</button>
          </div>
        </div>
      </div>
      <div class="week">
        <button v-for="(day,i) in week" :key="day" :disabled="busy||day<today||day>limit"
          :aria-pressed="day===date" @click="date=day">
          <span>{{day===today?'今天':'周'+'一二三四五六日'[i]}}</span><b>{{day.slice(5).replace('-','/')}}</b>
        </button>
      </div>
      <div class="between hint">
        <span>点击选取 30 分钟，或拖选连续时段，最长 4 小时。</span>
        <RouterLink to="/reservations">查看我的预约 →</RouterLink>
      </div>
      <RoomTimeline v-if="visible.length" :rooms="visible" :elapsed="elapsed" :from="from" :to="to" :active="active" :disabled="busy"
        @pick="pick" @open="openRoom"/>
      <div v-else class="empty">{{busy?'正在加载自习室…':rooms.length?'没有符合条件的自习室，请调整或清空条件。':'暂无自习室数据。'}}</div>
    </section>
  </div>
  <div v-if="current" ref="results" class="split seat-results">
    <section class="panel stack">
      <div class="between"><h2>{{current.name}} · 座位图</h2><span class="pill good">空闲 {{free}} / {{current.seats.length}}</span></div>
      <div class="between">
        <strong>{{current.buildingName}} · {{date}}　{{start}}–{{end}}</strong>
        <button @click="table?.scrollIntoView()">返回时间表 ↑</button>
      </div>
      <p class="muted">当日开放　{{current.status==='CLOSED'?'闭馆':current.openingHours?.map(h=>h.startTime.slice(0,5)+'–'+h.endTime.slice(0,5)).join('、')||'暂无开放时段'}}</p>
      <p v-if="!isOpen" class="notice">该时段未开放，请改选其他时间。</p>
      <p v-else-if="!free" class="notice">该时段没有空闲座位。</p>
      <div class="seatgrid">
        <button v-for="{seat:s,state,matches} in seatRows" :key="s.id" :class="state" :disabled="busy||state==='MAINTENANCE'||state==='CLOSED'"
          :aria-label="s.seatNo+' · '+labels[state]" :aria-pressed="selected?.id===s.id" @click="selectSeat(s,state==='AVAILABLE')">
          <strong>{{s.seatNo}}</strong>{{selected?.id===s.id?'已选':labels[state]}}
          <span v-for="p in matches" :key="p.start">{{p.start.slice(0,5)}}–{{p.end.slice(0,5)}}</span>
          <span v-if="s.attributes.length">{{s.attributes.join(' · ')}}</span>
        </button>
      </div>
    </section>
    <section class="panel stack summary" :class="{chosen:inspect}">
      <h2>{{selected?'预约确认':'座位详情'}}</h2>
      <p v-if="error||expired" role="alert">{{expired?'开始时间已过，请重新选择未来的时段。':error}}</p>
      <template v-if="inspect">
        <div><h3>{{current.name}} · {{inspect.seatNo}}</h3><small>{{inspect.attributes.join(' · ')}}</small></div>
        <p>{{date}}　{{start}} – {{end}}</p>
        <div v-if="inspect.occupied.length" class="daily">
          <strong>当天占用时段</strong>
          <p v-for="p in inspect.occupied" :key="p.start">{{p.start.slice(0,5)}}–{{p.end.slice(0,5)}}　{{p.mine?'我的预约':'他人已约'}}</p>
        </div>
        <small v-if="selected">开始前超过 30 分钟可取消。请在开始后 15 分钟内签到，短时预约须在结束前签到。</small>
        <p v-else-if="!eligible">预约资格暂停中。</p>
        <p v-else-if="!expired">所选时段有冲突，请更换时间或座位。</p>
        <div class="row">
          <button @click="selected=undefined;inspect=undefined" :disabled="busy">重选</button>
          <button v-if="selected" class="primary" :disabled="busy||expired" @click="book">确认预约</button>
        </div>
      </template>
      <p v-else class="muted">点击座位查看当天占用时段，选择空闲座位后可确认预约。</p>
    </section>
  </div>
</template>
<style scoped>
.filters{display:grid;grid-template-columns:minmax(120px,1fr) minmax(180px,1.5fr) minmax(145px,1fr) 245px auto;gap:14px;align-items:end}
.filters button,.dates button{padding-inline:12px}
.attribute-picker{position:relative;display:grid;gap:6px}
#seat-attributes{height:44px;justify-content:space-between;font-size:15px;font-weight:400;border-radius:8px;border-color:#c4d5d0}
#seat-attributes span{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
#seat-attributes svg{flex:none}
#seat-attributes[aria-expanded=true]{border-color:var(--green)}
#seat-attribute-options{position:absolute;top:calc(100% + 6px);right:0;z-index:5;min-width:100%;width:215px;max-height:300px;overflow:auto;
  padding:6px;background:white;border:1px solid var(--line);border-radius:12px;box-shadow:0 8px 24px #10353d24}
#seat-attribute-options label{padding:9px;border-radius:7px;cursor:pointer;overflow-wrap:anywhere}
#seat-attribute-options label:hover,#seat-attribute-options label:has(:checked){background:var(--mint);color:var(--green)}
#seat-attribute-options input{accent-color:var(--green);flex:none}
#seat-attribute-options .between{border-top:1px solid var(--line);margin-top:6px;padding:8px 3px 2px}
#seat-attribute-options button{min-height:34px;padding:4px 10px;font-size:13px}
.schedule,.schedule-body{display:grid;gap:15px;scroll-margin:16px}
.dates input{width:166px}
.week{display:grid;grid-template-columns:repeat(7,1fr);gap:6px}
.week button{gap:10px;background:#f7faf9;border-color:#e0eae6;color:var(--muted);font-weight:400;padding:10px 3px}
.week button[aria-pressed=true]{background:var(--green);color:white;border-color:var(--green)}
.week button:disabled{opacity:.55}
.hint{font-size:14px;color:var(--muted)}
.seat-results{scroll-margin:20px}
.daily{font-size:13px;max-height:130px;overflow:auto}
.seatgrid button.PARTIAL{color:#805008;background:#fff1d1;border-color:#efbf6b}
.seatgrid button.MINE{color:#1c5487;background:#e6f2ff;border-color:#9cc0e2}
.seatgrid button.OCCUPIED{color:#8b3726;background:#ffece7;border-color:#edb2a5}
@media(max-width:1320px){
  .filters{grid-template-columns:1fr 1.6fr 1fr}
  .filters .pair{grid-column:span 2}
}
@media(max-width:1100px){
  .week button{flex-direction:column;gap:2px}
  .filters .actions{flex-wrap:nowrap}
  .filters button{padding-inline:8px}
  .summary.chosen{max-height:52vh;overflow:auto;z-index:3}
}
@media(max-width:700px){
  .filters{grid-template-columns:1fr 1fr;gap:10px;align-items:start}
  .attribute-picker{grid-template-columns:minmax(0,1fr)}
  #seat-attribute-options{position:static;justify-self:end;width:calc(200% + 10px)}
  .filters .room-filter{grid-row:2;grid-column:span 2}
  .filters .actions,.filters .pair{grid-column:span 2}
  .filters button{flex:1}
  .dates{width:100%;justify-content:space-between;gap:6px}
  .dates input{width:150px}
  .dates button{font-size:13px;padding:5px;min-height:36px}
  .dates .actions{gap:4px}
  .week{gap:3px}
  .week button{font-size:12px;padding:7px 0}
  .hint{font-size:13px}
  .schedule-body{padding:14px;gap:12px}
}
</style>
