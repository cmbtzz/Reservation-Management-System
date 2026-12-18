<script setup lang="ts">
import {onMounted,ref} from 'vue'
import {useRoute} from 'vue-router'
import {api,errorText} from '../../api'
import {stamp} from '../../model'
interface Entry {id:number;action:string;operatorId:number|null;targetType:string;targetId:number;reason:string;result:string;createdAt:string;traceId:string}
const route=useRoute()
const types:Record<string,string>={reservation:'预约',building:'楼栋',study_room:'自习室',room:'房间签到码',seat:'座位',violation:'违约'}
const actions:Record<string,string>={SAVE:'保存场地',DELETE:'删除场地',OPENING_RULE:'设置开放规则',SET_CODE:'设置签到码',ISSUE_DOOR_CODE:'自动签发签到码',CREATE:'创建预约',CANCEL:'取消预约',CHECK_IN:'现场签到',MANUAL_CHECK_IN:'人工签到',CHECK_OUT:'签退',APPEAL:'申诉',CONFIRM:'确认违约',KEEP:'维持认定',REVOKE:'撤销违约',SUPPLEMENT:'退回补充',RETURN_FOR_INFO:'退回补充'}
const targetType=ref(String(route.query.targetType||'')),targetId=ref(String(route.query.targetId||'')),operatorId=ref('')
const page=ref(1),logs=ref<Entry[]>([]),busy=ref(false),error=ref('')
let query=new URLSearchParams()
async function load(next=1,refresh=true){
  busy.value=true;error.value=''
  if(refresh){
    query=new URLSearchParams()
    if(targetType.value)query.set('targetType',targetType.value)
    if(targetId.value)query.set('targetId',targetId.value)
    if(operatorId.value)query.set('operatorId',operatorId.value)
  }
  query.set('page',String(next))
  try{logs.value=await api<Entry[]>('admin/audit-logs?'+query);page.value=next}
  catch(e){error.value=errorText(e);logs.value=[]}finally{busy.value=false}
}
onMounted(()=>load())
</script>
<template>
  <form class="fields panel" @submit.prevent="load()">
    <label>对象类型<select v-model="targetType"><option value="">全部类型</option><option v-for="(label,key) in types" :key="key" :value="key">{{label}}</option></select></label>
    <label>对象 ID<input v-model.trim="targetId" inputmode="numeric" pattern="[1-9][0-9]*" placeholder="全部对象"></label>
    <label>操作人 ID<input v-model.trim="operatorId" inputmode="numeric" pattern="[1-9][0-9]*" placeholder="全部操作人"></label>
    <button :disabled="busy" class="primary">查询日志</button>
  </form>
  <p v-if="error" role="alert">{{error}}</p>
  <section class="panel stack">
    <div class="between"><h2>操作记录</h2><small>按时间倒序 · 每页 50 条</small></div>
    <p v-if="busy||!logs.length" class="empty">{{busy?'正在加载…':'没有匹配的操作记录'}}</p>
    <article v-for="entry in logs" :key="entry.id" class="line">
      <div class="between"><h3>{{actions[entry.action]||entry.action}} · {{types[entry.targetType.toLowerCase()]||entry.targetType}} #{{entry.targetId}}</h3>
        <span class="pill" :class="entry.result==='SUCCESS'?'good':'warn'">{{entry.result==='SUCCESS'?'成功':entry.result}}</span>
      </div>
      <p class="muted">{{stamp(entry.createdAt,true)}} · {{entry.operatorId?'操作人 #'+entry.operatorId:'系统'}}</p>
      <p v-if="entry.reason">{{entry.reason}}</p>
      <p v-if="entry.traceId" class="muted">追踪编号　{{entry.traceId}}</p>
    </article>
    <div class="row"><button :disabled="busy||page===1" @click="load(page-1,false)">上一页</button>第 {{page}} 页<button :disabled="busy||logs.length<50" @click="load(page+1,false)">下一页</button></div>
  </section>
</template>
