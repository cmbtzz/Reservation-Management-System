<script setup lang="ts">
import {onMounted,ref} from 'vue'
import {api,errorText} from '../../api'
import {type Profile,type Booking,stamp,time,bookingLabels} from '../../model'
import Library from '../../Library.vue'
import Icon from '../../Icon.vue'
const profile=ref<Profile>(), bookings=ref<Booking[]>([]),error=ref(''),busy=ref(true)
async function load(){
  busy.value=true;error.value=''
  try{
    const [me,pending,active]=await Promise.all([api<Profile>('me'),api<Booking[]>('reservations/mine?status=PENDING'),api<Booking[]>('reservations/mine?status=IN_USE')])
    profile.value=me
    bookings.value=[...active,...pending].sort((a,b)=>Date.parse(a.startAt)-Date.parse(b.startAt))
  }catch(e){error.value=errorText(e)}finally{busy.value=false}
}
onMounted(load)
</script>
<template>
  <div v-if="error" class="row" role="alert">{{error}} <button @click="load">重试</button></div>
  <p v-else-if="busy" role="status">正在读取预约…</p>
  <template v-else-if="profile">
    <section class="welcome panel">
      <div class="stack">
        <h2>你好，{{profile.name}}</h2>
        <p>{{profile.canReserve?'选一个适合你的学习时段。':'预约资格已暂停，请查看违约记录。'}}</p>
        <div><RouterLink class="btn" :to="profile.canReserve?'/seats':'/violations'">{{profile.canReserve?'找座预约':'查看违约'}}<Icon name="arrow"/></RouterLink></div>
      </div>
      <Library/>
    </section>
    <div class="split">
      <section class="panel stack">
        <div class="between"><h2>待签到与使用中</h2><RouterLink to="/reservations">全部预约 →</RouterLink></div>
        <div v-if="!bookings.length" class="empty"><Icon name="calendar"/>暂无待签到或使用中的预约</div>
        <article v-for="b in bookings.slice(0,4)" :key="b.id" class="line stack">
          <div class="between"><h3>{{b.roomName}} · {{b.seatNo}}</h3><span class="pill" :class="b.status">{{bookingLabels[b.status]}}</span></div>
          <div class="between"><p>{{stamp(b.startAt)}} — {{time(b.endAt)}}<br><small v-if="b.status==='PENDING'">请在 {{time(b.checkinDeadline)}} 前签到</small></p>
            <RouterLink class="btn" :to="'/check-in?id='+b.id">{{b.status==='IN_USE'?'去签退':'去签到'}}</RouterLink></div>
        </article>
      </section>
      <section class="panel stack">
        <div class="between"><h2>预约信用</h2><span class="pill" :class="profile.canReserve?'good':'warn'">{{profile.canReserve?'可预约':'暂停预约'}}</span></div>
        <p class="muted">30 天内累计 3 次确认违约，暂停预约 7 天。可在违约记录中提交申诉。</p>
        <RouterLink to="/violations">查看违约记录 →</RouterLink>
        <RouterLink class="line" to="/profile">个人资料与联系方式 →</RouterLink>
      </section>
    </div>
  </template>
</template>
<style scoped>
.welcome{display:flex;align-items:center;justify-content:space-between;padding:0 5%;background:linear-gradient(110deg,#123942,#216257);color:white;overflow:hidden}
.welcome div.stack{padding:30px 0;flex:1}
.welcome h2{font-size:clamp(22px,2.5vw,34px)}
.welcome svg.library{width:38%;max-width:370px;align-self:end;margin-top:10px}
@media(max-width:600px){.welcome svg.library{width:41%;margin-right:-6%}.welcome div.stack{padding:20px 0}}
</style>
