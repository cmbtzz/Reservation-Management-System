<script setup lang="ts">
import { computed, ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { setSessionToken } from './api'
const router = useRouter()
const role = ref(sessionStorage.getItem('rms.role'))
const links = computed(() => router.getRoutes().filter(r => typeof r.meta.nav === 'string' && (!r.meta.role || r.meta.role === role.value)))
function sync() {
  role.value = sessionStorage.getItem('rms.role')
  if (!sessionStorage.getItem('rms.token') && !['/login','/register','/status'].includes(router.currentRoute.value.path)) router.replace('/login')
}
onMounted(() => window.addEventListener('rms-session',sync))
onUnmounted(() => window.removeEventListener('rms-session',sync))
</script>
<template><header class="site-bar"><strong>校园自习室预约</strong>
<nav v-if="role" aria-label="主导航"><RouterLink v-for="link in links" :key="link.path" :to="link.path">{{ link.meta.nav }}</RouterLink><button @click="setSessionToken(null)">退出</button></nav></header><router-view /></template>
<style>
:root { font-family: "Microsoft YaHei", sans-serif; color:#183932; background:#f7f9f8; }
body { margin:0 } * { box-sizing:border-box }
.site-bar { padding:.9rem max(4vw,1rem); background:#17483f; color:white; display:flex; align-items:center; flex-wrap:wrap; gap:1rem 2rem }
.site-bar nav {display:flex; flex-wrap:wrap; align-items:center; gap:.8rem} .site-bar a {color:white} .site-bar button {color:white;background:transparent;border:1px solid #aec9bb;padding:.3rem .7rem;cursor:pointer}
.identity-card {width:min(28rem,92%);margin:8vh auto;padding:2rem;background:white;border:1px solid #c5d7ce;border-radius:8px}
.identity-card form,.identity-card label {display:grid;gap:.4rem} .identity-card form {gap:1rem;margin-bottom:1rem}
.identity-card input,.identity-card button {padding:.65rem;font:inherit;border-radius:4px;border:1px solid #8da79f}
.identity-card button {background:#155849;color:white;cursor:pointer} .identity-card a {color:#155849}
</style>
