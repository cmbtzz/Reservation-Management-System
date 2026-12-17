<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { save, errorText, setSessionToken } from '../../api'
import { home } from '../../router'
import Library from '../../Library.vue'
import Icon from '../../Icon.vue'
const router=useRouter(),route=useRoute()
const register=computed(()=>route.path==='/register')
const account=ref(''),password=ref(''),name=ref(''),message=ref(''),pending=ref(false)
async function submit(){
  if(pending.value)return
  pending.value=true
  message.value=''
  try{
    const credentials={account:account.value,password:password.value}
    if(register.value)await save('auth/register',{...credentials,name:name.value})
    const session=await save<{token:string;role:string}>('auth/login',credentials)
    sessionStorage.setItem('rms.role',session.role)
    setSessionToken(session.token)
    await router.replace(home())
  }catch(e){message.value=errorText(e)}
  finally{pending.value=false}
}
</script>
<template>
  <main class="auth">
    <section class="cover">
      <div class="brand"><Icon name="book"/>校园自习室预约</div>
      <div class="intro"><h1>为专注，留一个座位。</h1><p>查找自习室，安排接下来的一段学习时间。</p></div>
      <Library/>
    </section>
    <section class="access">
      <form class="stack" @submit.prevent="submit">
        <div><h1>{{register?'学生注册':'欢迎回来'}}</h1>
          <p class="muted">{{register?'使用学号创建个人预约账号。':'使用学生或管理员账号登录'}}</p>
        </div>
        <label>账号<input v-model.trim="account" required maxlength="64" placeholder="请输入账号" autocomplete="username"></label>
        <label v-if="register">姓名<input v-model.trim="name" required maxlength="80" autocomplete="name"></label>
        <label>密码<input v-model="password" required type="password" :minlength="register?8:1" maxlength="72" :placeholder="register?'至少 8 个字符，最多 72 字节':'请输入密码'" :autocomplete="register?'new-password':'current-password'"></label>
        <p v-if="message" role="alert">{{message}}</p>
        <button class="primary" :disabled="pending">{{pending?'请稍候…':register?'注册并登录':'登录'}}<Icon name="arrow"/></button>
        <div class="row between"><RouterLink :to="register?'/login':'/register'">{{register?'已有账号，去登录':'注册学生账号'}}</RouterLink><RouterLink class="muted" to="/status">服务状态</RouterLink></div>
      </form>
    </section>
  </main>
</template>
