export default [
  { path: '/check-in', component: () => import('./AttendancePage.vue'), props: {admin:false}, meta:{nav:'签到签退',role:'STUDENT'} },
  { path: '/admin/check-in', component: () => import('./AttendancePage.vue'), props: {admin:true}, meta:{nav:'现场签到管理',role:'ADMIN'} }
]
