<script setup lang="ts">
import {computed, ref} from 'vue'
import {roomLabel} from '../../model'
import {type DayRoom, minutes, hhmm, segments, freeCount} from './schedule'

const props=defineProps<{
  rooms:DayRoom[]; elapsed:number; from:number; to:number; active:number; disabled:boolean
}>()
const emit=defineEmits<{pick:[room:number,start:string,end:string];open:[room:number]}>()
const scroller=ref<HTMLElement>()
function scrollHours(direction:number){
  scroller.value?.scrollBy({left:direction*156,behavior:'smooth'})
}
const hours=computed(()=>props.rooms.flatMap(r=>r.openingHours??[]))
const first=computed(()=>Math.floor(Math.min(420,...hours.value.map(h=>minutes(h.startTime)))/60)*60)
const last=computed(()=>Math.ceil(Math.max(1320,...hours.value.map(h=>minutes(h.endTime)))/60)*60)
const length=computed(()=>last.value-first.value)
const ticks=computed(()=>Array.from({length:length.value/60+1},(_,n)=>first.value+n*60))
const rows=computed(()=>props.rooms.map(room=>({
  room, periods:segments(room,first.value,last.value,props.elapsed),
  free:props.from<props.to&&props.from>=props.elapsed&&props.to-props.from<=240?freeCount(room,props.from,props.to):null
})))
const pos=(n:number)=>(n-first.value)/length.value*100+'%'
function span(start:number,end:number){
  return {left:pos(Math.max(first.value,start)),width:(Math.min(last.value,end)-Math.max(first.value,start))/length.value*100+'%'}
}
const drag=ref<{room:number;anchor:number;cursor:number;pointer:number}>()
const range=computed(()=>{
  if(drag.value){
    const {room,anchor,cursor}=drag.value
    return {room,start:Math.min(anchor,cursor),end:Math.max(anchor,cursor)+30}
  }
  if(props.from<props.to&&props.to-props.from<=240&&props.from>=props.elapsed&&props.from<last.value&&props.to>first.value)
    return {room:props.active,start:props.from,end:props.to}
})
function at(e:PointerEvent){
  const box=(e.currentTarget as HTMLElement).getBoundingClientRect()
  const cell=Math.floor((e.clientX-box.left)/box.width*length.value/30)
  return first.value+30*Math.min(length.value/30-1,Math.max(0,cell))
}
function begin(e:PointerEvent,room:number){
  if(props.disabled||e.button!==0||!e.isPrimary)return
  const anchor=at(e)
  const track=e.currentTarget as HTMLElement
  track.setPointerCapture(e.pointerId)
  drag.value={room,anchor,cursor:anchor,pointer:e.pointerId}
}
function move(e:PointerEvent){
  if(drag.value?.pointer===e.pointerId)drag.value.cursor=at(e)
}
function finish(e:PointerEvent){
  if(drag.value?.pointer!==e.pointerId)return
  move(e)
  const selected=range.value
  drag.value=undefined
  if(selected)emit('pick',selected.room,hhmm(selected.start),hhmm(selected.end))
}
</script>

<template>
  <div class="legend">
    <span><i class="free"></i>可预约</span><span><i class="partial"></i>部分已约</span>
    <span><i class="full"></i>已约满</span><span><i class="mine"></i>我的预约</span>
    <span><i class="closed"></i>未开放 / 已过</span>
  </div>
  <div class="scroll-controls">
    <button @click="scrollHours(-1)" aria-label="向前查看三个小时">← 早些</button>
    <small>左右滑动时间刻度</small>
    <button @click="scrollHours(1)" aria-label="向后查看三个小时">晚些 →</button>
  </div>
  <div ref="scroller" class="grid-scroll" tabindex="0" aria-label="自习室时间表，可横向滚动">
    <div class="matrix" :style="{'--hours':length/60}">
      <div class="line-row header-row">
        <div class="room-info">自习室 <small>北京时间</small></div>
        <div class="axis">
          <span v-for="n in ticks" :key="n" :style="{left:pos(n)}">{{hhmm(n)}}</span>
        </div>
      </div>
      <div class="line-row" v-for="{room,periods,free} in rows" :key="room.id">
        <button class="room-info" :class="{current:active===room.id}" :disabled="disabled" @click="emit('open',room.id)">
          <strong>{{room.name}}</strong><small>{{room.buildingName}} · {{room.floor}}</small>
          <small v-if="free!==null" class="count">{{free}} 座可约</small>
          <small v-else>{{room.status==='OPEN'?room.seats.length+' 座':'闭馆'}}</small>
        </button>
        <div class="time-track" :aria-label="roomLabel(room)"
             @pointerdown="begin($event,room.id)" @pointermove="move" @pointerup="finish"
             @pointercancel="drag=undefined" @lostpointercapture="drag=undefined">
          <div v-for="p in periods" :key="p.start" class="period" :class="p.state" :style="span(p.start,p.end)">
            <span v-if="p.end-p.start>=90&&['partial','full','mine'].includes(p.state)">{{p.label}}</span>
          </div>
          <button v-for="i in length/30" :key="i" class="cell" :disabled="disabled"
            :aria-label="room.name+' '+hhmm(first+(i-1)*30)+' 至 '+hhmm(first+i*30)"
            :title="hhmm(first+(i-1)*30)+'–'+hhmm(first+i*30)+' · '+(first+(i-1)*30<elapsed?'开始时间已过':freeCount(room,first+(i-1)*30,first+i*30)+' 座可约')"
            @click="!$event.detail && emit('pick',room.id,hhmm(first+(i-1)*30),hhmm(first+i*30))"></button>
          <div v-if="range&&(!range.room||range.room===room.id)" class="selection" :style="span(range.start,range.end)">
            <span v-if="range.room" :class="{early:range.start<first+60,late:range.end>last-60}">{{hhmm(range.start)}}–{{hhmm(range.end)}}</span>
          </div>
          <div v-if="elapsed>first&&elapsed<last" class="now" :style="{left:pos(elapsed)}"></div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.legend{display:flex;flex-wrap:wrap;gap:6px 18px;font-size:13px;color:#455f65}
.legend span{display:flex;align-items:center;gap:6px}
.legend i{width:18px;height:12px;border:1px solid #16353120;border-radius:3px}
.free{background:#e5f5ed}
.partial{background:#ffe3a5;color:#744706}
.full{background:#f5b8aa;color:#7c2719}
.mine{background:#badbfa;color:#154876}
.closed,.past{background:repeating-linear-gradient(135deg,#e8edef 0 5px,#f2f5f6 5px 9px)}
.grid-scroll{overflow:auto;border-radius:12px;border:1px solid var(--line)}
.matrix{--label:162px;min-width:calc(var(--label) + var(--hours)*52px + 48px);font-size:13px}
.line-row{display:grid;grid-template-columns:var(--label) 1fr;align-items:stretch;background:white;border-bottom:1px solid var(--line)}
.line-row:last-child{border:0}
.room-info{position:sticky;left:0;z-index:2;display:flex;align-items:start;justify-content:center;flex-direction:column;
  gap:0;font-size:14px;padding:10px 14px;text-align:left;background:#f5f9f7;color:var(--dark);border:none;border-radius:0;border-right:1px solid var(--line)}
.room-info small{font-size:12px}
.room-info.current,.room-info:enabled:hover{background:#146d59;color:white}
.room-info.current small,.room-info:enabled:hover small{color:white}
.count{color:var(--green);font-weight:600}
.header-row,.header-row .room-info{background:#eff5f3}
.header-row .room-info{flex-direction:row;justify-content:space-between;align-items:center;font-weight:600}
.axis,.time-track{position:relative;margin:0 24px}
.axis span{position:absolute;top:50%;transform:translate(-50%,-50%);color:#466169;font-size:12px;white-space:nowrap}
.time-track{display:flex;align-items:stretch;margin-block:10px;min-height:44px;isolation:isolate;touch-action:pan-y;user-select:none}
.period,.selection,.now{position:absolute;inset-block:0;pointer-events:none}
.period{display:grid;place-items:center;overflow:hidden;white-space:nowrap;font-size:12px;font-weight:600}
.cell,.cell:enabled:hover{flex:1;padding:0;min-height:42px;cursor:crosshair;border:0;border-radius:0;background:transparent;border-left:1px solid #245a4829}
.cell:nth-last-of-type(odd){border-left:1px dashed #245a481f}
.cell:last-of-type{border-right:1px solid #245a4829}
.cell{z-index:1}
.cell:enabled:hover{background:#11654a1f;box-shadow:inset 0 0 0 1px #146d59}
.selection{z-index:1;background:#146d5938;border:2px solid var(--green);border-radius:5px;display:grid;align-items:center;justify-items:center}
.selection span{position:absolute;white-space:nowrap;background:var(--green);color:white;padding:2px 6px;border-radius:5px;font-size:12px}
.selection .early{left:0}
.selection .late{right:0}
.scroll-controls{display:none}
@media(max-width:1390px){
  .scroll-controls{display:flex;justify-content:space-between;align-items:center}
  .scroll-controls button{padding:3px 10px;font-size:13px;min-height:34px}
}
.now{width:2px;background:#b85030;z-index:1}
.now:before{content:"";position:absolute;left:-3px;top:-3px;background:inherit;border-radius:50%;width:8px;height:8px}
@media(max-width:660px){.matrix{--label:106px}.room-info{padding:8px;font-size:13px}.header-row small{display:none}.legend{gap:6px 12px}}
</style>
