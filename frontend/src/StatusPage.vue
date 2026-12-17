<script setup lang="ts">
import {onMounted,ref} from 'vue'
import {api} from './api'
const busy=ref(false), message=ref('')
async function check(){
  busy.value=true
  try{await api('health');message.value='服务连接正常'}
  catch{message.value='暂时无法连接服务，请稍后重试'}
  finally{busy.value=false}
}
onMounted(check)
</script>
<template><main class="panel stack" style="margin:12vh auto;max-width:min(440px,92%)"><h1>服务状态</h1>
  <p role="status">{{busy?'检查中…':message}}</p><button @click="check" :disabled="busy">重新检查</button><RouterLink to="/">返回首页</RouterLink>
</main></template>
