import './booking.css'
export default [
  {path:'/seats',component:()=>import('./Seats.vue'),meta:{nav:'找座预约',icon:'seat',role:'STUDENT',order:2}},
  {path:'/reservations',component:()=>import('./Records.vue'),meta:{nav:'我的预约',icon:'calendar',role:'STUDENT',order:3}},
  {path:'/admin/rooms',component:()=>import('./Venues.vue'),meta:{nav:'场地维护',icon:'building',role:'ADMIN',order:3}},
  {path:'/admin/reservations',component:()=>import('./Records.vue'),meta:{nav:'预约查询',icon:'calendar',role:'ADMIN',order:2}}
]
