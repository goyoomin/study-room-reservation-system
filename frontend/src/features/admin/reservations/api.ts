import { z } from 'zod'
const id=z.string().regex(/^[1-9][0-9]{0,18}$/).refine(v=>BigInt(v)<=9223372036854775807n)
const date=z.string().regex(/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/).refine(v=>{const t=Date.parse(`${v}T00:00:00Z`);return !v.startsWith('0000')&&Number.isFinite(t)&&new Date(t).toISOString().slice(0,10)===v})
const filtersSchema=z.strictObject({startDate:date.optional(),endDate:date.optional(),roomId:id.optional(),status:z.enum(['ACTIVE','CANCELLED']).optional(),sort:z.enum(['startAt,asc','startAt,desc','createdAt,desc']).default('startAt,asc'),page:z.number().int().min(0).max(2147483647).default(0),size:z.number().int().min(1).max(100).default(20)}).superRefine((v,c)=>{
  if(Boolean(v.startDate)!==Boolean(v.endDate))c.addIssue({code:'custom',message:'날짜를 함께 입력해 주세요.'})
  if(v.startDate&&v.endDate){const d=(Date.parse(`${v.endDate}T00:00:00Z`)-Date.parse(`${v.startDate}T00:00:00Z`))/86400000;if(d<0||d>=90)c.addIssue({code:'custom',message:'최대 90일입니다.'})}
})
export type Filters=z.infer<typeof filtersSchema>
export function parseFilters(input:Record<string,unknown>):Filters{return filtersSchema.parse(Object.fromEntries(Object.entries(input).filter(([,v])=>v!=='')))}
const time=z.iso.datetime({offset:true})
const rowSchema=z.strictObject({id,memberId:id,roomId:id,roomName:z.string(),memberName:z.string(),startAt:time,endAt:time,attendeeCount:z.number().int().min(1).max(100),status:z.enum(['ACTIVE','CANCELLED']),createdAt:time,updatedAt:time,cancelledAt:time.nullable(),cancelledBy:id.nullable()})
const pageSchema=z.strictObject({content:z.array(rowSchema),page:z.number().int().nonnegative(),size:z.number().int().min(1).max(100),totalElements:z.number().int().nonnegative().refine(Number.isSafeInteger)})
export class AdminReservationsError extends Error {readonly status:number;constructor(status:number){super('예약 현황을 불러오지 못했습니다.');this.status=status}}
export function createAdminReservationsApi(base=import.meta.env.BASE_URL){
  const endpoint=`${base.replace(/\/?$/,'/')}api/v1/admin/reservations`
  return {async list(filters:Filters,signal:AbortSignal){
    const params=new URLSearchParams(Object.entries(filters).map(([k,v])=>[k,String(v)]))
    const response=await fetch(`${endpoint}?${params}`,{signal,credentials:'same-origin',cache:'no-store',headers:{Accept:'application/json'}})
    if(!response.ok)throw new AdminReservationsError(response.status)
    const result=pageSchema.parse(await response.json())
    if(result.page!==filters.page||result.size!==filters.size||result.content.length>result.size)throw new AdminReservationsError(502)
    return result
  }}
}
export const adminReservationsApi=createAdminReservationsApi()
