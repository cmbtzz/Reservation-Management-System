import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import StatusPage from './StatusPage.vue'

// Each feature owns src/modules/<feature>/routes.ts and its default route array.
const features = import.meta.glob<RouteRecordRaw[]>('./modules/*/routes.ts', {
  eager: true, import: 'default'
})

export const router = createRouter({
  history: createWebHistory(),
  routes: [{ path: '/status', component: StatusPage }, ...Object.values(features).flat()]
})

if (!router.getRoutes().some(route => route.path === '/')) {
  router.addRoute({ path: '/', redirect: '/me' })
}

router.beforeEach(to => {
  if (['/status', '/login', '/register'].includes(to.path)) return true
  if (!sessionStorage.getItem('rms.token')) return '/login'
  if (to.meta.role && to.meta.role !== sessionStorage.getItem('rms.role')) return '/me'
  return true
})
