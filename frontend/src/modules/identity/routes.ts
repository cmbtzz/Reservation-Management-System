import type { RouteRecordRaw } from 'vue-router'
export default [
  { path: '/login', component: () => import('./LoginPage.vue') },
  { path: '/register', component: () => import('./LoginPage.vue') },
  { path: '/me', component: () => import('./ProfilePage.vue'), meta: { nav: '个人中心' } }
] satisfies RouteRecordRaw[]
