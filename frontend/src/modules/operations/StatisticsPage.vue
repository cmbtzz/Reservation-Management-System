<script setup lang="ts">
import {ref,onMounted,computed} from 'vue'
import {api,request,errorText} from '../../api'
import {type Room,type Slot,dateAt,percent,roomLabel} from '../../model'
interface Report {reservationRate:number|null;checkInRate:number|null;noShowCount:number;popularSlots:Slot[]}
const from=ref(dateAt(-6)),to=ref(dateAt()),room=ref(0),rooms=ref<Room[]>([])
const report=ref<Report>(),error=ref(''),busy=ref(false),lastQuery=ref(''),caption=ref('')
const peak=computed(()=>Math.max(1,...(report.value?.popularSlots.map(s=>s.seatMinutes)??[])))
async function query(){
  busy.value=true;error.value=''
  try{
    const q=new URLSearchParams({fromDate:from.value,toDate:to.value})
    if(room.value)q.set('roomId',String(room.value))
    const name=rooms.value.find(r=>r.id===room.value)?.name??'全部自习室'
    const title=name+' · '+from.value+' 至 '+to.value
    report.value=await api<Report>('admin/statistics?'+q)
    lastQuery.value=q.toString();caption.value=title
  }catch(e){report.value=undefined;error.value=errorText(e)}finally{busy.value=false}
}
async function download(){
  busy.value=true;error.value=''
  try{
    const response=await request('admin/statistics.csv?'+lastQuery.value)
    const url=URL.createObjectURL(await response.blob())
    const link=document.createElement('a')
    link.href=url;link.download='statistics.csv';link.click()
    setTimeout(()=>URL.revokeObjectURL(url),1000)
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
onMounted(async()=>{
  try{rooms.value=await api<Room[]>('rooms');await query()}catch(e){error.value=errorText(e)}
})
</script>
<template>
  <form class="panel fields" @submit.prevent="query">
    <label>自习室<select v-model="room"><option :value="0">全部自习室</option><option v-for="r in rooms" :key="r.id" :value="r.id">{{roomLabel(r)}}</option></select></label>
    <label>开始日期<input v-model="from" type="date" required></label>
    <label>结束日期<input v-model="to" type="date" :min="from" required></label>
    <button class="primary" :disabled="busy">查询统计</button>
  </form>
  <p v-if="error" role="alert">{{error}}</p>
  <template v-if="report">
    <div class="between"><small>{{caption}}</small><button @click="download" :disabled="busy">导出本次查询 CSV</button></div>
    <div class="metrics">
      <div class="metric">预约率<strong>{{percent(report.reservationRate)}}</strong></div>
      <div class="metric">签到率<strong>{{percent(report.checkInRate)}}</strong></div>
      <div class="metric">未签到预约<strong>{{report.noShowCount}}</strong></div>
    </div>
    <section class="panel stack">
      <div class="between"><h2>热门时段</h2><small>按已签到预约的座位分钟排序</small></div>
      <p v-if="!report.popularSlots.length" class="empty">所选日期暂无已签到时段</p>
      <div v-for="s in report.popularSlots" :key="s.slot" class="bar">
        <strong>{{s.slot}}</strong><div class="track"><i :style="{width:s.seatMinutes*100/peak+'%'}"></i></div><span>{{s.seatMinutes}} 分钟</span>
      </div>
    </section>
  </template>
</template>
