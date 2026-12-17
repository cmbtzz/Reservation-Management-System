import './operations.css'
export default [
  {path:'/admin/overview',component:()=>import('./Overview.vue'),meta:{nav:'运营概览',icon:'home',role:'ADMIN',order:1}},
  {path:'/violations',component:()=>import('./ViolationsPage.vue'),props:{admin:false},meta:{nav:'我的违约',icon:'flag',role:'STUDENT',order:5}},
  {path:'/admin/violations',component:()=>import('./ViolationsPage.vue'),props:{admin:true},meta:{nav:'违约复核',icon:'flag',role:'ADMIN',order:5}},
  {path:'/admin/statistics',component:()=>import('./StatisticsPage.vue'),meta:{nav:'使用统计',icon:'chart',role:'ADMIN',order:6}},
  {path:'/admin/audit-logs',component:()=>import('./AuditPage.vue'),meta:{nav:'审计日志',icon:'log',role:'ADMIN',order:7}}
]
