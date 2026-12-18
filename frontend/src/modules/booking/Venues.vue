<script setup lang="ts">
import {onMounted,ref,reactive,computed,watch} from 'vue'
import {api,save as write,ApiError,errorText} from '../../api'
import {type Room,type Seat,roomLabel,dateAt,tags,stamp,time} from '../../model'

interface Building {id:number;name:string}
interface Rule {roomId:number;weekday:number;startTime:string;endTime:string;effectiveFrom:string;effectiveUntil?:string}
interface Inventory {buildings:Building[];rooms:Room[];seats:Seat[];rules:Rule[]}
interface Conflict {id:number;reservationNo:string;seatNo:string;startAt:string;endAt:string}
const data=ref<Inventory>({buildings:[],rooms:[],seats:[],rules:[]})
const busy=ref(false),msg=ref(''),error=ref(''),conflicts=ref<Conflict[]>([])
const tabs=['楼栋','自习室','座位','开放规则']
const tab=ref('楼栋'),roomId=ref(0)
const building=reactive({id:0,name:''})
const room=reactive({id:0,buildingId:0,name:'',floor:'',location:'',status:'OPEN'})
const seat=reactive({id:0,seatNo:'',status:'AVAILABLE',attributes:''})
const seats=computed(()=>data.value.seats.filter(s=>s.roomId===roomId.value))
const target=computed(()=>data.value.rooms.find(r=>r.id===roomId.value))
const weekday=ref(1),date=ref(dateAt(1))
const rules=computed(()=>data.value.rules.filter(r=>r.roomId===roomId.value&&r.weekday===weekday.value))
const periods=ref<{startTime:string;endTime:string}[]>([])
function resetPeriods(){
  periods.value=rules.value.filter(r=>r.effectiveFrom<=date.value&&(!r.effectiveUntil||r.effectiveUntil>date.value))
    .map(r=>({startTime:r.startTime,endTime:r.endTime})).sort((a,b)=>a.startTime.localeCompare(b.startTime))
  if(!periods.value.length)periods.value.push({startTime:'07:00',endTime:'22:00'})
}
function editRoom(){
  const r=data.value.rooms.find(r=>r.id===room.id)
  Object.assign(room,{buildingId:r?.buildingId??data.value.buildings[0]?.id??0,name:r?.name??'',floor:r?.floor??'',location:r?.location??'',status:r?.status??'OPEN'})
}
function editSeat(id:number){
  const s=seats.value.find(s=>s.id===id)
  Object.assign(seat,{id,seatNo:s?.seatNo??'',status:s?.status??'AVAILABLE',attributes:s?.attributes?.join('，')??''})
}
function clear(){error.value='';msg.value='';conflicts.value=[]}
watch(tab,clear)
const selection=computed(()=>{
  if(tab.value==='楼栋'){
    const b=data.value.buildings.find(b=>b.id===building.id)
    return b && {path:'buildings',id:b.id,label:b.name}
  }
  if(tab.value==='自习室'){
    const r=data.value.rooms.find(r=>r.id===room.id)
    return r && {path:'rooms',id:r.id,label:roomLabel(r)}
  }
  if(tab.value==='座位'){
    const s=seats.value.find(s=>s.id===seat.id)
    return s && target.value && {path:'seats',id:s.id,label:roomLabel(target.value)+' · '+s.seatNo}
  }
})
watch([()=>building.id,()=>room.id,()=>seat.id,roomId],()=>{if(!busy.value)clear()})
watch([weekday,date,roomId],resetPeriods)
watch(roomId,()=>editSeat(0))
async function reload(){
  data.value=await api<Inventory>('admin/venues')
  if(!target.value) roomId.value=data.value.rooms[0]?.id??0
  if(!data.value.buildings.some(b=>b.id===building.id)) Object.assign(building,{id:0,name:''})
  if(!data.value.rooms.some(r=>r.id===room.id)){
    room.id=0
    editRoom()
  }else if(!data.value.buildings.some(b=>b.id===room.buildingId)) editRoom()
  if(!seats.value.some(s=>s.id===seat.id)) editSeat(0)
  resetPeriods()
}
async function load(){
  busy.value=true;clear()
  try{await reload()}catch(e){error.value=errorText(e)}finally{busy.value=false}
}
function showError(e:unknown){
  if(e instanceof ApiError&&e.code==='ACTIVE_RESERVATIONS'){
    conflicts.value=(e.data as {affectedReservations:Conflict[]})?.affectedReservations??[]
  }
  error.value=conflicts.value.length?'存在有效预约，请先处理下方预约。':errorText(e)
}
async function removeSelected(){
  const item=selection.value
  if(!item||busy.value)return
  if(!confirm('确定删除'+tab.value+'「'+item.label+'」吗？删除后将从场地列表移除，历史预约仍会保留。'))return
  clear();busy.value=true
  try{
    await api('admin/'+item.path+'/'+item.id,{method:'DELETE'})
    msg.value='已删除'+tab.value+'「'+item.label+'」'
    await reload()
  }catch(e){showError(e)}finally{busy.value=false}
}
async function submit(){
  clear();busy.value=true
  try{
    if(tab.value==='开放规则'){
      const sorted=[...periods.value].sort((a,b)=>a.startTime.localeCompare(b.startTime))
      if(sorted.some((r,i)=>r.startTime.padEnd(8,':00')>=r.endTime.padEnd(8,':00')||(i>0&&sorted[i-1].endTime.padEnd(8,':00')>r.startTime.padEnd(8,':00')))){
        error.value='请检查每段起止时间，开放时段不能重叠。';return
      }
      if(!confirm('确定从 '+date.value+' 起替换该自习室每周'+week[weekday.value-1]+'的全部开放时段？'))return
      await write('admin/rooms/'+roomId.value+'/opening-rules',sorted.map(r=>({...r,weekday:weekday.value,effectiveFrom:date.value})),'PUT')
    }else{
      const entity=tab.value==='楼栋'?building:tab.value==='自习室'?room:seat
      const path=tab.value==='楼栋'?'buildings':tab.value==='自习室'?'rooms':'seats'
      const {id,...body}=entity
      const payload=tab.value==='座位'?{...body,roomId:roomId.value,attributes:tags(seat.attributes)}:body
      const result=await write<{id:number}>('admin/'+path+(id?'/'+id:''),payload,id?'PUT':'POST')
      entity.id=result.id
      if(path==='rooms')roomId.value=result.id
    }
    msg.value='已保存'+tab.value
    await reload()
  }catch(e){showError(e)}finally{busy.value=false}
}
const week='一二三四五六日'
onMounted(load)
</script>
<template>
  <div class="actions"><button v-for="t in tabs" :key="t" :disabled="busy" :aria-pressed="tab===t" @click="tab=t">{{t}}</button></div>
  <p role="status">{{msg}}</p>
  <p v-if="error" role="alert">{{error}}</p>
  <section v-if="conflicts.length" class="panel stack">
    <h2>受影响预约 · {{conflicts.length}} 笔</h2>
    <div v-for="c in conflicts" :key="c.id" class="between line"><span>{{c.seatNo}} · {{stamp(c.startAt)}} – {{time(c.endAt)}}</span>
      <RouterLink :to="'/admin/reservations?reservationNo='+encodeURIComponent(c.reservationNo)">{{c.reservationNo}}</RouterLink></div>
  </section>
  <div class="columns">
    <form class="panel stack" @submit.prevent="submit" :inert="busy">
      <div class="between"><h2>{{tab}}维护</h2><button type="button" :disabled="busy" @click="load">刷新</button></div>
      <template v-if="tab==='楼栋'">
        <label>选择楼栋<select v-model="building.id" @change="building.name=data.buildings.find(b=>b.id===building.id)?.name??''"><option :value="0">新增楼栋</option><option v-for="b in data.buildings" :key="b.id" :value="b.id">{{b.name}}</option></select></label>
        <label>名称<input v-model.trim="building.name" required maxlength="80"></label>
      </template>
      <template v-else-if="tab==='自习室'">
        <label>选择自习室<select v-model="room.id" @change="editRoom"><option :value="0">新增自习室</option><option v-for="r in data.rooms" :key="r.id" :value="r.id">{{roomLabel(r)}}</option></select></label>
        <label>所在楼栋<select v-model="room.buildingId" required><option v-for="b in data.buildings" :key="b.id" :value="b.id">{{b.name}}</option></select></label>
        <div class="pair"><label>名称<input v-model.trim="room.name" required maxlength="80"></label><label>楼层<input v-model.trim="room.floor" required maxlength="20"></label></div>
        <label>位置描述<input v-model.trim="room.location" maxlength="160"></label>
        <label>开放状态<select v-model="room.status"><option value="OPEN">开放</option><option value="CLOSED">闭馆</option></select></label>
      </template>
      <template v-else>
        <label>自习室<select v-model="roomId" required><option v-for="r in data.rooms" :key="r.id" :value="r.id">{{roomLabel(r)}}</option></select></label>
        <template v-if="tab==='座位'">
          <label>选择座位<select v-model="seat.id" @change="editSeat(seat.id)"><option :value="0">新增座位</option><option v-for="s in seats" :key="s.id" :value="s.id">{{s.seatNo}}</option></select></label>
          <label>编号<input required maxlength="32" v-model.trim="seat.seatNo"></label>
          <label>座位属性<input v-model="seat.attributes" placeholder="如 靠窗，电源，安静区"></label>
          <small>多个标签用逗号分开，每项最多 32 字，共 20 项。留空可清除属性。</small>
          <label>维护状态<select v-model="seat.status"><option value="AVAILABLE">可用</option><option value="MAINTENANCE">维护中</option></select></label>
        </template>
        <template v-else>
          <div class="pair"><label>星期<select v-model="weekday"><option v-for="n in 7" :key="n" :value="n">周{{week[n-1]}}</option></select></label>
            <label>生效日期<input type="date" required :min="dateAt()" v-model="date"></label></div>
          <div v-for="(period,i) in periods" :key="i" class="stack line">
            <div class="between"><strong>时段 {{i+1}}</strong><button v-if="periods.length>1" type="button" @click="periods.splice(i,1)">移除</button></div>
            <div class="pair"><label>开始<input required type="time" step="1" v-model="period.startTime"></label><label>结束<input required type="time" step="1" v-model="period.endTime"></label></div>
          </div>
          <button type="button" :disabled="periods.length>=100" @click="periods.push({startTime:'',endTime:''})">＋ 添加时段</button>
          <small>保存后将从生效日起替换该星期几的全部时段，包括已安排的未来规则。相邻时段会合并。</small>
        </template>
      </template>
      <p v-if="tab==='自习室'&&!room.buildingId" class="notice">请先新增楼栋。</p>
      <p v-if="['座位','开放规则'].includes(tab)&&!roomId" class="notice">请先新增自习室。</p>
      <button class="primary" :disabled="busy||(tab==='自习室'&&!room.buildingId)||(['座位','开放规则'].includes(tab)&&!roomId)">保存{{tab}}</button>
      <button v-if="selection" class="danger" type="button" :disabled="busy" @click="removeSelected">删除{{tab}}</button>
      <small v-else-if="tab!=='开放规则'" class="muted">选择已有{{tab}}后可编辑或删除。</small>
    </form>
    <section class="panel stack" :inert="busy">
      <template v-if="tab==='开放规则'">
        <h2>已保存的周{{week[weekday-1]}}时段</h2>
        <p v-if="!rules.length" class="muted">尚未设置该日开放时段</p>
        <div v-for="r in rules" :key="r.startTime+r.effectiveFrom" class="line"><strong>{{r.startTime}} – {{r.endTime}}</strong>
          <p class="muted">{{r.effectiveFrom}} 起 {{r.effectiveUntil?'至 '+r.effectiveUntil+' 前':''}}</p></div>
      </template>
      <template v-else-if="tab==='座位'">
        <h2>{{target?.name}} · 共 {{seats.length}} 座</h2>
        <div class="seatgrid"><button v-for="s in seats" :key="s.id" :aria-pressed="seat.id===s.id" type="button" @click="editSeat(s.id)"><strong>{{s.seatNo}}</strong>{{s.status==='AVAILABLE'?'可用':'维护中'}}<span>{{s.attributes.join(' · ')}}</span></button></div>
      </template>
      <template v-else>
        <h2>{{data.buildings.length}} 栋 · {{data.rooms.length}} 间自习室</h2>
        <p v-if="!data.rooms.length" class="muted">依次添加楼栋、自习室和座位，再设置开放规则。</p>
        <div v-for="r in data.rooms" :key="r.id" class="line">
          <h3>{{roomLabel(r)}}</h3><p class="muted">{{r.status==='OPEN'?'开放':'闭馆'}} · {{r.capacity}} 座　{{r.location}}</p>
          <div class="actions">
            <button type="button" @click="roomId=r.id;tab='座位'">管理座位</button>
            <button type="button" @click="room.id=r.id;editRoom();tab='自习室'">编辑自习室</button>
          </div>
        </div>
      </template>
    </section>
  </div>
</template>
