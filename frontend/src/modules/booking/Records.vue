<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {useRoute} from 'vue-router'
import {api} from '../../api'
type Item={id:number,reservationNo:string,roomName:string,seatNo:string,startAt:string,endAt:string,status:string,account:string}
const admin=useRoute().path.startsWith('/admin/'),items=ref<Item[]>([]),page=ref(1),status=ref(''),account=ref(''),no=ref(''),busy=ref(false),msg=ref('')
const labels:Record<string,string>={PENDING:'待签到',IN_USE:'使用中',COMPLETED:'已完成',CANCELLED:'已取消',NO_SHOW:'未签到'}
async function load(){busy.value=true;try{const q=new URLSearchParams({page:String(page.value)});if(status.value)q.set('status',status.value);if(admin&&account.value)q.set('account',account.value);if(admin&&no.value)q.set('reservationNo',no.value)
 items.value=await api((admin?'admin/reservations':'reservations/mine')+'?'+q);msg.value=items.value.length?'':'没有符合条件的预约'
 }catch(e){msg.value=String(e)}finally{busy.value=false}}
async function cancel(x:Item){if(!confirm('取消 '+x.roomName+' '+x.seatNo+' 的预约？'))return;busy.value=true;try{await api('reservations/'+x.id+'/cancel',{method:'POST'});await load();msg.value='预约已取消'}catch(e){msg.value=String(e)}finally{busy.value=false}}
onMounted(load)
</script>
<template><main class="booking"><h1>{{admin?'预约查询':'我的预约'}}</h1><form @submit.prevent="page=1;load()">
<label v-if="admin">账号<input v-model.trim="account"></label><label v-if="admin">预约编号<input v-model.trim="no"></label><label>状态<select v-model="status"><option value="">全部</option><option v-for="(label,key) in labels" :value="key">{{label}}</option></select></label><button :disabled="busy">查询</button></form><p role="status">{{msg}}</p>
<article v-for="x in items" :key="x.id"><h2>{{x.roomName}} · {{x.seatNo}}</h2><p>{{x.startAt.slice(0,16).replace('T',' ')}} 至 {{x.endAt.slice(11,16)}} · {{labels[x.status]}}</p><p>预约编号 {{x.reservationNo}} <span v-if="admin"> · {{x.account}}</span></p><router-link v-if="x.status==='PENDING'||(!admin&&x.status==='IN_USE')" :to="{path:admin?'/admin/check-in':'/check-in',query:{id:x.id}}">{{admin?'人工签到':(x.status==='IN_USE'?'签退':'签到')}}</router-link> <button v-if="!admin&&x.status==='PENDING'" :disabled="busy||Date.parse(x.startAt)-Date.now()<=1800000" @click="cancel(x)">取消预约</button></article>
<div class="actions"><button :disabled="busy||page===1" @click="page--;load()">上一页</button><span>第 {{page}} 页</span><button :disabled="busy||items.length<50" @click="page++;load()">下一页</button></div></main></template>

