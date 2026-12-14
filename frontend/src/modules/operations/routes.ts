export default [
  { path:'/violations',component:()=>import('./ViolationsPage.vue'),props:{admin:false},meta:{nav:'我的违约',role:'STUDENT'} },
  { path:'/admin/violations',component:()=>import('./ViolationsPage.vue'),props:{admin:true},meta:{nav:'违约复核',role:'ADMIN'} },
  { path:'/admin/statistics',component:()=>import('./StatisticsPage.vue'),meta:{nav:'使用统计',role:'ADMIN'} }
]
