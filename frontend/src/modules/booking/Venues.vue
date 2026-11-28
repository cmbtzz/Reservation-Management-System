<script setup lang="ts">
import {onMounted,ref,reactive} from 'vue'
import {api} from '../../api'
type Building={id:number,name:string}
type Room=Building&{buildingId:number,floor:string,status:string}
type Seat={id:number,seatNo:string,roomId:number,status:string}
type Rule={roomId:number,weekday:number,startTime:string,endTime:string,effectiveFrom:string,effectiveUntil?:string}
const inventory=ref<{buildings:Building[],rooms:Room[],seats:Seat[],rules:Rule[]}>({buildings:[],rooms:[],seats:[],rules:[]})
const busy=ref(false),msg=ref(''),b=reactive({id:0,name:''}),r=reactive({id:0,buildingId:0,name:'',floor:'',status:'OPEN'}),s=reactive({id:0,roomId:0,seatNo:'',status:'AVAILABLE'}),g=reactive({roomId:0,weekday:1,startTime:'07:00',endTime:'22:00',effectiveFrom:new Date(Date.now()+115200000).toISOString().slice(0,10)})
async function reload(){inventory.value=await api('admin/venues');r.buildingId ||=inventory.value.buildings[0]?.id||0;s.roomId ||=inventory.value.rooms[0]?.id||0;g.roomId ||=s.roomId}
onMounted(async()=>{try{await reload()}catch(e){msg.value=String(e)}})
async function save(path:string,method:string,body:object){busy.value=true;try{await api(path,{method,body:JSON.stringify(body)});await reload();msg.value='已保存'}catch(e){msg.value=String(e)}finally{busy.value=false}}
function selectBuilding(){Object.assign(b,inventory.value.buildings.find(x=>x.id===b.id)??{name:''})}
function selectRoom(){Object.assign(r,inventory.value.rooms.find(x=>x.id===r.id)??{name:'',floor:'',status:'OPEN'})}
function selectSeat(){Object.assign(s,inventory.value.seats.find(x=>x.id===s.id)??{seatNo:'',status:'AVAILABLE'})}
</script>
<template><main class="booking"><h1>场地维护</h1><p role="status" aria-live="polite">{{msg}}</p>
<section><h2>楼栋</h2><form @submit.prevent="save('admin/buildings'+(b.id?'/'+b.id:''),b.id?'PUT':'POST',{name:b.name})">
<label>选择楼栋<select v-model="b.id" @change="selectBuilding"><option :value="0">新增楼栋</option><option v-for="x in inventory.buildings" :value="x.id">{{x.name}}</option></select></label><label>名称<input required maxlength="80" v-model.trim="b.name"></label><button :disabled="busy">保存楼栋</button></form></section>
<section><h2>自习室</h2><form @submit.prevent="save('admin/rooms'+(r.id?'/'+r.id:''),r.id?'PUT':'POST',r)">
<label>选择自习室<select v-model="r.id" @change="selectRoom"><option :value="0">新增自习室</option><option v-for="x in inventory.rooms" :value="x.id">{{x.name}}</option></select></label>
<label>所在楼栋<select v-model="r.buildingId" required><option v-for="x in inventory.buildings" :value="x.id">{{x.name}}</option></select></label><label>名称<input required maxlength="80" v-model.trim="r.name"></label><label>楼层<input required maxlength="20" v-model.trim="r.floor"></label><label>开放状态<select v-model="r.status"><option value="OPEN">开放</option><option value="CLOSED">闭馆</option></select></label><button :disabled="busy||!r.buildingId">保存自习室</button></form></section>
<section><h2>座位</h2><form @submit.prevent="save('admin/seats'+(s.id?'/'+s.id:''),s.id?'PUT':'POST',s)">
<label>自习室<select v-model="s.roomId" @change="s.id=0;selectSeat()"><option v-for="x in inventory.rooms" :value="x.id">{{x.name}}</option></select></label><label>选择座位<select v-model="s.id" @change="selectSeat"><option :value="0">新增座位</option><option v-for="x in inventory.seats.filter(y=>y.roomId===s.roomId)" :value="x.id">{{x.seatNo}}</option></select></label><label>编号<input required maxlength="32" v-model.trim="s.seatNo"></label><label>维护状态<select v-model="s.status"><option value="AVAILABLE">可用</option><option value="MAINTENANCE">维护中</option></select></label><button :disabled="busy||!s.roomId">保存座位</button></form></section>
<section><h2>每周开放时间</h2><form @submit.prevent="save('admin/rooms/'+g.roomId+'/opening-rules','PUT',g)">
<label>自习室<select v-model="g.roomId"><option v-for="x in inventory.rooms" :value="x.id">{{x.name}}</option></select></label><label>每周<select v-model="g.weekday"><option v-for="n in 7" :value="n">{{'一二三四五六日'[n-1]}}</option></select></label><label>开始<input required type="time" v-model="g.startTime"></label><label>结束<input required type="time" v-model="g.endTime"></label><label>从哪天生效<input required type="date" v-model="g.effectiveFrom"></label><button :disabled="busy||!g.roomId">替换该日规则</button></form>
<ul><li v-for="x in inventory.rules.filter(y=>y.roomId===g.roomId)">周{{'一二三四五六日'[x.weekday-1]}} {{x.startTime}} 至 {{x.endTime}} · {{x.effectiveFrom}} 起</li></ul></section></main></template>

