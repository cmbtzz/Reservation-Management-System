export default [
  {path:'/check-in',component:()=>import('./AttendancePage.vue'),props:{admin:false},meta:{nav:'签到签退',icon:'scan',role:'STUDENT',order:4}},
  {path:'/admin/check-in',component:()=>import('./AttendancePage.vue'),props:{admin:true},meta:{nav:'现场签到',icon:'scan',role:'ADMIN',order:4}},
  {path:'/admin/rooms/:id/door-code',component:()=>import('./DoorCodePage.vue'),meta:{title:'门口签到屏',role:'ADMIN'}}
]
