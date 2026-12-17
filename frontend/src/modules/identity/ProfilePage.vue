<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { api,save,errorText } from '../../api'
import type {Profile} from '../../model'
const profile=ref<Profile>(),contact=ref(''),message=ref(''),error=ref(''),pending=ref(false)
async function load(){
  error.value=''
  try{profile.value=await api<Profile>('me');contact.value=profile.value.contact??''}
  catch(e){error.value=errorText(e)}
}
async function update(){
  pending.value=true;message.value='';error.value=''
  try{await save('me',{contact:contact.value},'PATCH');message.value='联系方式已保存'}
  catch(e){error.value=errorText(e)}finally{pending.value=false}
}
onMounted(load)
</script>
<template>
  <div v-if="error" role="alert">{{error}} <button v-if="!profile" @click="load">重试</button></div>
  <div v-if="profile" class="columns">
    <form class="panel stack" @submit.prevent="update">
      <div class="between"><h2>{{profile.name}}</h2><span class="pill">{{profile.role==='ADMIN'?'管理员':'学生'}}</span></div>
      <p>账号　{{profile.account}}</p>
      <label>联系方式<input v-model.trim="contact" maxlength="128" :disabled="pending" placeholder="手机号或电子邮箱"></label>
      <button class="primary" :disabled="pending">保存联系方式</button>
      <p role="status">{{message}}</p>
    </form>
    <section v-if="profile.role==='STUDENT'" class="panel stack">
      <h2>预约资格</h2><p>{{profile.canReserve?'当前可以正常预约':'预约资格已暂停，请核对违约记录。'}}</p>
      <RouterLink to="/violations">查看违约与申诉 →</RouterLink>
    </section>
  </div>
</template>
