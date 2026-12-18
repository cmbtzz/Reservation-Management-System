import type { Room, Seat } from '../../model'

export interface Period { start: string; end: string }
export interface Occupancy extends Period { mine: boolean }
export interface DaySeat extends Seat { occupied: Occupancy[] }
export interface DayRoom extends Room { seats: DaySeat[] }

export function minutes(value: string) {
  const [h,m,s=0]=value.split(':').map(Number)
  return h*60+m+s/60
}
export function hhmm(n: number) {
  return String(Math.floor(n/60)).padStart(2,'0')+':'+String(Math.floor(n%60)).padStart(2,'0')
}
export function opens(room: DayRoom, from: number, to: number) {
  return room.status==='OPEN' && room.openingHours?.some(p=>minutes(p.startTime)<=from && minutes(p.endTime)>=to)
}
export function conflicts(seat: DaySeat, from: number, to: number) {
  return seat.occupied.filter(p=>minutes(p.start)<to && minutes(p.end)>from)
}
export function freeCount(room: DayRoom, from: number, to: number) {
  if(!opens(room,from,to))return 0
  return room.seats.filter(s=>s.status==='AVAILABLE'&&!conflicts(s,from,to).length).length
}

// Split at actual booking boundaries, even when a reservation starts between grid marks.
export function segments(room: DayRoom, first: number, last: number, elapsed: number) {
  const seats=room.seats.filter(s=>s.status==='AVAILABLE')
  const points=new Set([first,last])
  for(const p of room.openingHours??[]) {
    points.add(minutes(p.startTime));points.add(minutes(p.endTime))
  }
  for(const seat of seats)for(const p of seat.occupied) {
    points.add(minutes(p.start));points.add(minutes(p.end))
  }
  if(elapsed>first&&elapsed<last)points.add(elapsed)
  const times=Array.from(points).filter(n=>n>=first&&n<=last).sort((a,b)=>a-b)
  return times.slice(1).map((end,i)=>{
    const start=times[i]
    const occupied=seats.flatMap(s=>conflicts(s,start,end))
    const free=seats.length-occupied.length
    const state=end<=elapsed?'past':!opens(room,start,end)||!seats.length?'closed':
      !free?'full':occupied.some(p=>p.mine)?'mine':occupied.length?'partial':'free'
    const label={past:'已过',closed:'未开放',full:'已约满',mine:'我的预约',partial:'部分已约',free:'可预约'}[state]
    return {start,end,state,label,free}
  })
}
