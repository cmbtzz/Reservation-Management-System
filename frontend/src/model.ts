import { ref, onUnmounted } from 'vue'

export interface Room {
  id:number; name:string; buildingId:number; buildingName:string; floor:string; location?:string
  status:string; capacity:number; openForSlot?:boolean
  openingHours?:{startTime:string;endTime:string}[]
}
export interface Seat {id:number;seatNo:string;roomId:number;status:string;attributes:string[]}
export interface Profile {id:number;name:string;account:string;role:string;contact:string|null;canReserve:boolean}
export interface Booking {
  id:number; reservationNo:string; roomId:number; roomName:string; seatNo:string; account:string
  startAt:string; endAt:string; status:string; checkinDeadline:string
  checkedInAt?:string; checkedOutAt?:string; checkInMethod?:string
}
export interface Slot {slot:string;seatMinutes:number}
export const bookingLabels:Record<string,string> = {
  PENDING:'待签到',IN_USE:'使用中',COMPLETED:'已完成',CANCELLED:'已取消',NO_SHOW:'未签到'
}
export const roomLabel = (r:Room) => [r.buildingName,r.name,r.floor].filter(Boolean).join(' · ')
export const percent = (n:number|null) => n===null ? '无数据' : (n*100).toFixed(1)+'%'
export const dateAt = (days=0) => new Date(Date.now()+28800000+days*86400000).toISOString().slice(0,10)
export function stamp(value:string|number, seconds=false) {
  return new Date(new Date(value).getTime()+28800000).toISOString().slice(0,seconds?19:16).replace('T',' ')
}
export const time = (value:string) => stamp(value).slice(11)
export const tags = (raw:string) => [...new Set(raw.split(/[,，、]/).map(s=>s.trim()).filter(Boolean))]
export function useNow() {
  const now=ref(Date.now())
  const timer=window.setInterval(()=>{ now.value=Date.now() },1000)
  onUnmounted(()=>clearInterval(timer))
  return now
}
