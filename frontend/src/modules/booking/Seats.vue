<script setup lang="ts">
import {ref,onMounted,watch} from 'vue'
import {api} from '../../api'
type Room={id:number,name:string,floor:string,status:string}
type Seat={id:number,seatNo:string,status:string}
const rooms=ref<Room[]>([]),room=ref(0),seats=ref<Seat[]>([]),selected=ref<Seat>(),msg=ref(''),busy=ref(false)
const tomorrow=new Date(Date.now()+86400000+8*3600000).toISOString().slice(0,10)
const date=ref(tomorrow),start=ref('14:00'),end=ref('16:00')
const labels:Record<string,string>={AVAILABLE:'空闲',OCCUPIED:'已预约',MAINTENANCE:'维护中',CLOSED:'未开放'}
const interval=()=>({startAt:date.value+'T'+start.value+':00+08:00',endAt:date.value+'T'+end.value+':00+08:00'})
watch([room,date,start,end],()=>{seats.value=[];selected.value=undefined;msg.value=''})
onMounted(async()=>{try{rooms.value=await api('rooms');room.value=rooms.value[0]?.id??0}catch(e){msg.value=String(e)}})
async function search(){busy.value=true;selected.value=undefined;seats.value=[];try{
 seats.value=await api('rooms/'+room.value+'/seats?'+new URLSearchParams(interval()));msg.value=seats.value.length?'请选择一个空闲座位':'此房间暂无座位'
 }catch(e){msg.value=String(e)}finally{busy.value=false}}
async function book(){if(!selected.value)return;busy.value=true;try{
 const r=await api<{reservationNo:string}>('reservations',{method:'POST',body:JSON.stringify({seatId:selected.value.id,...interval()})})
 selected.value=undefined;seats.value=[];msg.value='预约成功，预约编号 '+r.reservationNo
 }catch(e){msg.value=String(e);selected.value=undefined;seats.value=[]}finally{busy.value=false}}
</script>
<template><main class="booking"><h1>找座预约</h1><section><form @submit.prevent="search">
<label>自习室<select v-model="room" :disabled="busy"><option v-for="r in rooms" :value="r.id">{{r.name}} · {{r.floor}}</option></select></label>
<label>日期<input type="date" v-model="date" required :disabled="busy"></label><label>开始<input type="time" v-model="start" required :disabled="busy"></label><label>结束<input type="time" v-model="end" required :disabled="busy"></label>
<button class="primary" :disabled="busy||!room">查询座位</button></form></section><p role="status">{{msg}}</p>
<section v-if="seats.length"><h2>座位</h2><div class="seatgrid"><button v-for="s in seats" :key="s.id" :disabled="busy||s.status!=='AVAILABLE'" :aria-pressed="selected?.id===s.id" @click="selected=s">{{s.seatNo}} · {{labels[s.status]}}</button></div></section>
<section v-if="selected"><h2>确认预约</h2><p>{{selected.seatNo}} · {{date}} {{start}}–{{end}}（北京时间）</p><button class="primary" :disabled="busy" @click="book">确认预约</button></section><router-link to="/reservations">查看我的预约</router-link></main></template>

