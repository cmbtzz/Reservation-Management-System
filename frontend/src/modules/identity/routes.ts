export default [
  { path:'/login', component:()=>import('./LoginPage.vue') },
  { path:'/register', component:()=>import('./LoginPage.vue') },
  { path:'/me', component:()=>import('./HomePage.vue'), meta:{nav:'学习首页',icon:'home',role:'STUDENT',order:1} },
  { path:'/profile', component:()=>import('./ProfilePage.vue'), meta:{nav:'个人中心',icon:'user',order:9} }
]
