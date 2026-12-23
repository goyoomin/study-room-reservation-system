import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { signup, login, adminCommand } from './auth-flows.js'

test('운영자 검색·정렬·페이지·비활성룸·권한 회수는 실제 서버와 연결된다',async({page})=>{
  const email=`search-${randomUUID()}@example.test`
  const operator=process.env.E2E_OPERATOR_EMAIL!, operatorPassword=process.env.E2E_OPERATOR_PASSWORD!
  await signup(page,email);await login(page,email)
  await page.goto('admin/reservations')
  await expect(page.getByText('운영자만 이용할 수 있습니다.')).toBeVisible()
  const denied=await page.request.get('api/v1/admin/reservations');expect(denied.status()).toBe(403)
  const variables={STUDYROOM_OPERATOR_EMAIL:operator,STUDYROOM_OPERATOR_PASSWORD:operatorPassword,STUDYROOM_TARGET_EMAIL:email}
  expect(adminCommand('set-role',{...variables,STUDYROOM_TARGET_ROLE:'ADMIN'})).toContain('완료')
  await page.goto('account');await expect(page.getByRole('link',{name:'로그인하기',exact:true})).toBeVisible()
  await login(page,email);await page.getByRole('link',{name:'예약 현황',exact:true}).click()
  await expect(page.getByRole('heading',{name:'운영자 예약 현황'})).toBeVisible()
  await page.getByLabel('시작일').fill(process.env.E2E_AVAILABLE_DATE!)
  await page.getByLabel('종료일').fill(process.env.E2E_AVAILABLE_DATE!)
  await page.getByLabel('룸 번호',{exact:true}).fill('9007199254740997')
  const search=async()=>{
    const expected={startDate:await page.getByLabel('시작일').inputValue(),endDate:await page.getByLabel('종료일').inputValue(),roomId:await page.getByLabel('룸 번호',{exact:true}).inputValue(),status:await page.getByRole('combobox',{name:'예약 상태',exact:true}).inputValue(),sort:await page.getByRole('combobox',{name:'정렬',exact:true}).inputValue(),size:await page.getByRole('combobox',{name:'페이지 크기',exact:true}).inputValue(),page:'0'}
    const result=page.waitForResponse(r=>r.url().includes('/api/v1/admin/reservations?')&&r.request().method()==='GET'&&Object.entries(expected).every(([key,value])=>(new URL(r.url()).searchParams.get(key)??'')===value))
    await page.getByRole('button',{name:'검색',exact:true}).click()
    const response=await result;expect(response.status()).toBe(200);return response.json()
  }
  let data=await search();expect(data.totalElements).toBe(22);expect(data.content).toHaveLength(20)
  await expect(page.getByRole('region',{name:'예약 검색 결과'})).toContainText('전체 22건')
  await expect(page.locator('.reservation-results > li')).toHaveCount(20)
  const detailButton=page.getByRole('button',{name:'상세보기',exact:true}).first()
  await detailButton.focus();await detailButton.press('Enter')
  const detail=page.getByRole('dialog',{name:'예약 상세 정보'})
  await expect(detail).toBeVisible();await expect(detail.getByText(data.content[0].id,{exact:true})).toBeVisible()
  await expect(detail.getByText(data.content[0].memberName,{exact:true})).toBeVisible()
  expect(await detail.innerText()).not.toContain('example.test')
  await page.keyboard.press('Escape');await expect(detail).not.toBeVisible();await expect(detailButton).toBeFocused()
  await detailButton.click();await expect(detail).toBeVisible()
  await detail.getByRole('button',{name:'닫기',exact:true}).click();await expect(detail).not.toBeVisible()
  const next=page.waitForResponse(r=>r.url().includes('/api/v1/admin/reservations?')&&new URL(r.url()).searchParams.get('page')==='1')
  await page.getByRole('button',{name:'다음',exact:true}).click();expect((await next).status()).toBe(200)
  await expect(page.getByText('2 페이지',{exact:true})).toBeVisible();await expect(page.locator('.reservation-results > li')).toHaveCount(2)
  await page.getByRole('combobox',{name:'정렬',exact:true}).selectOption('createdAt,desc')
  data=await search();expect(data.page).toBe(0)
  const ids=data.content.map((r:{id:string})=>BigInt(r.id));expect(ids[0]>ids[1]).toBe(true)
  await page.getByRole('combobox',{name:'예약 상태',exact:true}).selectOption('CANCELLED')
  data=await search();expect(data.totalElements).toBe(2);expect(data.content.every((r:{status:string})=>r.status==='CANCELLED')).toBe(true)
  await expect(page.getByText('취소 시각',{exact:true})).toHaveCount(2)
  await page.getByLabel('룸 번호',{exact:true}).fill('9007199254740998')
  data=await search();expect(data.totalElements).toBe(1)
  await expect(page.locator('.reservation-results')).toContainText('비활성 운영검색룸')
  expect(await page.locator('.reservation-results').innerText()).not.toContain('example.test')
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
  if(test.info().project.name==='mobile')expect(await page.evaluate(()=>innerWidth)).toBeLessThan(500)
  expect(adminCommand('set-role',{...variables,STUDYROOM_TARGET_ROLE:'USER'})).toContain('완료')
  await page.goto('admin/reservations')
  await expect(page.getByRole('link',{name:'로그인하기',exact:true})).toBeVisible()
  await expect(page.locator('.reservation-results')).toHaveCount(0)
})
