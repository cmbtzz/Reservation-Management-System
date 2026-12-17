<script setup lang="ts">
import { computed, ref, onMounted, onUnmounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { setSessionToken } from './api'
import { home } from './router'
import Icon from './Icon.vue'
import './style.css'

const router=useRouter(), route=useRoute()
const role=ref(sessionStorage.getItem('rms.role'))
const open=ref(false)
const links=computed(()=>router.getRoutes().filter(r=>r.meta.nav && (!r.meta.role || r.meta.role===role.value))
  .sort((a,b)=>Number(a.meta.order)-Number(b.meta.order)))
function sync(){
  role.value=sessionStorage.getItem('rms.role')
  if(!sessionStorage.getItem('rms.token') && !['/login','/register','/status'].includes(route.path)) router.replace('/login')
}
watch(()=>route.fullPath,()=>open.value=false)
onMounted(()=>window.addEventListener('rms-session',sync))
onUnmounted(()=>window.removeEventListener('rms-session',sync))
</script>
<template>
  <RouterView v-if="!route.meta.nav" :key="route.path"/>
  <div v-else-if="role" class="layout" @keydown.esc="open=false">
    <div class="mobile-top">
      <RouterLink class="brand" :to="home()"><Icon name="book"/>校园自习室预约</RouterLink>
      <button @click="open=!open" aria-label="全部功能" :aria-expanded="open"><Icon name="menu"/></button>
    </div>
    <div v-if="open" class="shade" @click="open=false"></div>
    <aside :class="{open}">
      <RouterLink class="brand" :to="home()"><Icon name="book"/>校园自习室预约</RouterLink>
      <p class="workspace">{{role==='ADMIN'?'管理员工作台':'学生工作台'}}</p>
      <nav aria-label="主导航">
        <RouterLink v-for="link in links" :key="link.path" :to="link.path" @click="open=false">
          <Icon :name="String(link.meta.icon)"/>{{link.meta.nav}}
        </RouterLink>
      </nav>
      <button class="logout" @click="setSessionToken(null)"><Icon name="exit"/>退出登录</button>
    </aside>
    <main class="content">
      <div class="page-title"><h1>{{route.meta.nav}}</h1><span>北京时间 · UTC+8</span></div>
      <RouterView :key="route.path"/>
    </main>
    <nav class="dock" aria-label="快捷导航">
      <RouterLink v-for="link in links.slice(0,4)" :key="link.path" :to="link.path">
        <Icon :name="String(link.meta.icon)"/>{{link.meta.nav}}
      </RouterLink>
      <button @click="open=true" :class="{active: Number(route.meta.order)>4}"><Icon name="menu"/>更多</button>
    </nav>
  </div>
</template>
