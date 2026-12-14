<script setup lang="ts">
import { ref, watch } from 'vue'
import { api } from '../../api'
const props=defineProps<{admin:boolean}>()
interface Item {id:number;reservationNo:string;status:string;appealStatus:string;lastReason:string|null}
const items=ref<Item[]>([]),note=ref(''),choice=ref('CONFIRM'),current=ref(0),message=ref(''),busy=ref(false)
const labels:Record<string,string>={CANDIDATE:'待核实',CONFIRMED:'已确认',REVOKED:'已撤销',NONE:'未申诉',PENDING:'待复核',SUPPLEMENT:'待补充',RESOLVED:'已处理'}
async function load() {
  current.value=0
  try {items.value=await api(props.admin?'admin/violations':'violations/mine')}
  catch(e){items.value=[];message.value=e instanceof Error?e.message:'加载失败'}
}
watch(()=>props.admin,load,{immediate:true})
function allowed(item:Item) {
  if(item.status==='REVOKED') return false
  return props.admin?(item.appealStatus==='PENDING'||item.status==='CANDIDATE'&&item.appealStatus==='NONE'):['NONE','SUPPLEMENT'].includes(item.appealStatus)
}
async function submit(){
  busy.value=true
  try {await api(props.admin?`admin/violations/${current.value}/review`:`violations/${current.value}/appeal`,{method:'POST',body:JSON.stringify(props.admin?{decision:choice.value,reason:note.value}:{text:note.value})})
    message.value='已保存处理记录';await load()}
  catch(e){message.value=e instanceof Error?e.message:'保存失败'}finally{busy.value=false}
}
</script>
<template><main class="operations"><h1>{{ admin?'违约复核':'我的违约记录' }}</h1><p v-if="!items.length">暂无记录</p>
<article v-for="item in items" :key="item.id"><h2>预约 {{ item.reservationNo }}</h2>
<p>{{ labels[item.status] }} · {{ labels[item.appealStatus] }}</p><p v-if="item.lastReason">最近说明：{{item.lastReason}}</p>
<button v-if="allowed(item)&&current!==item.id" @click="current=item.id;note='';choice='CONFIRM'">{{admin?'处理':'提交申诉'}}</button>
<form v-if="current===item.id" @submit.prevent="submit"><label v-if="admin">决定<select v-model="choice"><option value="CONFIRM">确认违约</option><option value="REVOKE">撤销违约</option><option v-if="item.appealStatus==='PENDING'" value="SUPPLEMENT">要求补充说明</option></select></label>
<label>说明<textarea v-model="note" maxlength="1000" required /></label><button :disabled="busy">提交</button></form></article>
<p role="status">{{message}}</p></main></template><style scoped src="./operations.css"></style>
