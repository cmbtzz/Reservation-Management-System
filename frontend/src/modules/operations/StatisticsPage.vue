<script setup lang="ts">
import { ref } from 'vue'
import { api } from '../../api'
interface Report{reservationRate:number|null;checkInRate:number|null;popularSlots:{slot:string;seatMinutes:number}[]}
const day=new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Shanghai'}).format(new Date())
const from=ref(day),to=ref(day),room=ref(''),report=ref<Report>(),message=ref(''),busy=ref(false),lastQuery=ref('')
function percentage(n:number|null){return n===null?'无数据':(n*100).toFixed(1)+'%'}
async function query(){busy.value=true;message.value=''
  try {const q=new URLSearchParams({fromDate:from.value,toDate:to.value});if(room.value)q.set('roomId',room.value)
    report.value=await api<Report>('admin/statistics?'+q);lastQuery.value=q.toString()}
  catch(e){report.value=undefined;message.value=e instanceof Error?e.message:'查询失败'}finally{busy.value=false}}
async function download(){
  try{const token=sessionStorage.getItem('rms.token');const r=await fetch('/api/v1/admin/statistics.csv?'+lastQuery.value,{headers:token?{Authorization:'Bearer '+token}:{}})
    if(!r.ok)throw Error('导出失败，请检查登录状态')
    const url=URL.createObjectURL(await r.blob());const link=document.createElement('a');link.href=url;link.download='statistics.csv';link.click();setTimeout(()=>URL.revokeObjectURL(url),1000)}
  catch(e){message.value=e instanceof Error?e.message:'导出失败'}}
</script>
<template><main class="operations"><h1>使用统计</h1><form @submit.prevent="query">
<label>开始日期<input v-model="from" type="date" required></label><label>结束日期<input v-model="to" type="date" :min="from" required></label>
<label>自习室 ID（留空查询全部）<input v-model="room" pattern="[1-9][0-9]*" inputmode="numeric"></label><button :disabled="busy">查询统计</button></form>
<article v-if="report"><p>预约率 {{percentage(report.reservationRate)}}　签到率 {{percentage(report.checkInRate)}}</p><h2>热门时段</h2>
<p v-if="!report.popularSlots.length">暂无已签到时段</p><ol><li v-for="s in report.popularSlots" :key="s.slot">{{s.slot}} · {{s.seatMinutes}} 座位分钟</li></ol><button @click="download">导出本次查询 CSV</button></article>
<p role="status">{{message}}</p></main></template><style scoped src="./operations.css"></style>
