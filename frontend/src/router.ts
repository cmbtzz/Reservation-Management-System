import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import StatusPage from './StatusPage.vue'

const features = import.meta.glob<RouteRecordRaw[]>('./modules/*/routes.ts', {
  eager: true, import: 'default'
})
export const home = () => sessionStorage.getItem('rms.role')==='ADMIN' ? '/admin/overview' : '/me'
export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path:'/status',component:StatusPage },
    ...Object.values(features).flat(),
    { path:'/:pathMatch(.*)*',redirect:home }
  ],
  scrollBehavior: () => ({top:0})
})

router.beforeEach(to => {
  if (to.path==='/status') return
  const signedIn=!!sessionStorage.getItem('rms.token')
  if (['/login','/register'].includes(to.path)) return signedIn ? home() : true
  if (!signedIn) return '/login'
  if (to.meta.role && to.meta.role!==sessionStorage.getItem('rms.role')) return home()
})
router.afterEach(to => {
  document.title=(to.meta.title || to.meta.nav || (to.path==='/register'?'学生注册':to.path==='/login'?'登录':'服务状态'))+' · 校园自习室预约'
})
