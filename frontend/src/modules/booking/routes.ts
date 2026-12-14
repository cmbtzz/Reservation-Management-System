import type { RouteRecordRaw } from 'vue-router'
import './booking.css'
export default [
  {path:'/seats',component:()=>import('./Seats.vue'),meta:{nav:'找座预约',role:'STUDENT'}},
  {path:'/reservations',component:()=>import('./Records.vue'),meta:{nav:'我的预约',role:'STUDENT'}},
  {path:'/admin/rooms',component:()=>import('./Venues.vue'),meta:{nav:'场地维护',role:'ADMIN'}},
  {path:'/admin/reservations',component:()=>import('./Records.vue'),meta:{nav:'预约查询',role:'ADMIN'}}
] satisfies RouteRecordRaw[]

