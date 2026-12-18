<script setup lang="ts">
import {computed,onMounted,ref} from 'vue'
import {api,errorText} from '../../api'
import {percent,stamp,type Slot} from '../../model'
interface Overview {
  todayReservations:number;checkedInStudents:number;pendingReviews:number;utilization:number|null
  rooms:{roomId:number;roomName:string;openSeats:number;inUse:number;utilization:number|null}[]
  heatmap:{date:string;slots:Slot[]}[]
}
const report=ref<Overview>(),busy=ref(false),error=ref(''),selected=ref(''),updated=ref('')
const days=computed(()=>report.value?.heatmap.map(day=>{
  const slots=new Map(day.slots.map(s=>[s.slot,s.seatMinutes]))
  return {date:day.date,values:Array.from({length:24},(_,i)=>slots.get(String(i).padStart(2,'0')+':00')??0)}
})??[])
const peak=computed(()=>Math.max(0,...days.value.flatMap(d=>d.values)))
const describe=(day:string,h:number,m:number)=>day+' '+h+':00 – '+(h+1)+':00 · '+m+' 座位分钟'
async function load(){
  busy.value=true;error.value='';selected.value=''
  try{report.value=await api<Overview>('admin/overview');updated.value=stamp(Date.now(),true)}
  catch(e){error.value=errorText(e)}finally{busy.value=false}
}
onMounted(load)
</script>
<template>
  <div class="between"><p class="muted">{{updated?'更新于 '+updated:'今日运营情况'}}</p><button @click="load" :disabled="busy">{{busy?'刷新中…':'刷新概览'}}</button></div>
  <p v-if="error" role="alert">{{error}}</p>
  <template v-if="report">
    <div class="metrics">
      <RouterLink class="metric" to="/admin/reservations">今日预约<strong>{{report.todayReservations}}</strong></RouterLink>
      <RouterLink class="metric" to="/admin/check-in">今日签到人数<strong>{{report.checkedInStudents}}</strong></RouterLink>
      <RouterLink class="metric" to="/admin/statistics">当前使用率<strong>{{percent(report.utilization)}}</strong></RouterLink>
      <RouterLink class="metric" to="/admin/violations?pending=1">待复核事项<strong :style="{color:report.pendingReviews?'var(--orange)':'var(--ink)'}">{{report.pendingReviews}}</strong></RouterLink>
    </div>
    <section class="panel stack">
      <div class="between"><h2>近七天使用热力图</h2><RouterLink to="/admin/statistics">详细统计 →</RouterLink></div>
      <div v-if="peak" class="heatmap">
        <div class="heat"><span></span><span v-for="h in [0,4,8,12,16,20]" :key="h" style="grid-column:span 4">{{h}}时</span></div>
        <div v-for="day in days" :key="day.date" class="heat">
          <span>{{day.date.slice(5)}}</span>
          <button v-for="(m,h) in day.values" :key="h" :aria-label="describe(day.date,h,m)" :title="describe(day.date,h,m)"
            :style="{background:m?'rgba(14,115,88,'+(.16+.84*m/peak)+')':'#ebf1ee'}"
            @focus="selected=describe(day.date,h,m)" @click="selected=describe(day.date,h,m)" @mouseenter="selected=describe(day.date,h,m)"></button>
        </div>
      </div>
      <div class="between"><small>{{selected||(peak?'选择色块查看已签到预约的座位分钟':'近七天暂无已签到的座位分钟')}}</small><small v-if="peak" class="row">0 <i class="gradient"></i> {{peak}} 座位分钟</small></div>
    </section>
    <section class="panel stack">
      <div class="between"><h2>自习室实时使用率</h2><RouterLink to="/admin/rooms">场地维护 →</RouterLink></div>
      <div v-if="!report.rooms.length" class="empty">还没有自习室，请先添加楼栋和房间。</div>
      <div v-for="r in report.rooms" class="line stack" :key="r.roomId">
        <div class="between"><h3>{{r.roomName}}</h3><span>{{r.inUse}} / {{r.openSeats}} 座 · {{r.openSeats?percent(r.utilization):'当前无开放座位'}}</span>
          <RouterLink :to="'/admin/rooms/'+r.roomId+'/door-code'">打开门口签到屏</RouterLink></div>
        <div class="track"><i :style="{width:percent(r.utilization??0)}"></i></div>
      </div>
    </section>
  </template>
</template>
