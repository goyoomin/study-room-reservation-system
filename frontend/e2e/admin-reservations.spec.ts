import { expect, test, type Response } from '@playwright/test'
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
  const matchesSearch=async(pageNumber:number)=>{
    const expected={
      startDate:await page.getByLabel('시작일').inputValue(),
      endDate:await page.getByLabel('종료일').inputValue(),
      roomId:await page.getByLabel('룸 번호',{exact:true}).inputValue(),
      status:await page.getByRole('combobox',{name:'예약 상태',exact:true}).inputValue(),
      sort:await page.getByRole('combobox',{name:'정렬',exact:true}).inputValue(),
      size:await page.getByRole('combobox',{name:'페이지 크기',exact:true}).inputValue(),
      page:String(pageNumber),
    }
    return (response:Response)=>{
      const url=new URL(response.url())
      return response.request().method()==='GET'&&url.pathname.endsWith('/api/v1/admin/reservations')&&
        Object.entries(expected).every(([key,value])=>url.searchParams.get(key)===(value||null))
    }
  }
  const search=async()=>{
    const result=page.waitForResponse(await matchesSearch(0))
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
  const next=page.waitForResponse(await matchesSearch(1))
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
  await page.getByRole('link',{name:'내 계정',exact:true}).click()
  expect(adminCommand('set-role',{...variables,STUDYROOM_TARGET_ROLE:'USER'})).toContain('완료')
  // 전체 새로고침 없이 기존 ADMIN/예약 캐시가 있는 SPA로 재진입한다.
  await page.getByRole('link',{name:'예약 현황',exact:true}).click()
  await expect(page.getByRole('link',{name:'로그인하기',exact:true})).toBeVisible()
  await expect(page.locator('.reservation-results')).toHaveCount(0)
})


test('다른 탭의 실제 로그아웃 뒤 복귀 확인은 이전 예약자·상세·검색을 제거한다', async ({ page }) => {
  const email = `privacy-${randomUUID()}@example.test`
  await signup(page, email)
  expect(adminCommand('set-role', {
    STUDYROOM_OPERATOR_EMAIL: process.env.E2E_OPERATOR_EMAIL!,
    STUDYROOM_OPERATOR_PASSWORD: process.env.E2E_OPERATOR_PASSWORD!,
    STUDYROOM_TARGET_EMAIL: email, STUDYROOM_TARGET_ROLE: 'ADMIN',
  })).toContain('완료')
  await login(page, email)
  const loaded = page.waitForResponse(response => response.url().includes('/api/v1/admin/reservations?') && response.status() === 200)
  await page.getByRole('link', { name: '예약 현황', exact: true }).click()
  const data = await (await loaded).json()
  expect(data.content.length).toBeGreaterThan(0)
  const memberName: string = data.content[0].memberName
  await expect(page.getByRole('region', { name: '예약 검색 결과' })).toContainText(memberName)
  await page.getByRole('button', { name: '상세보기', exact: true }).first().click()
  await expect(page.getByRole('dialog')).toBeVisible()
  const other = await page.context().newPage()
  try {
    await other.goto('account')
    await expect(other.getByText(email, { exact: true })).toBeVisible()
    await other.getByRole('button', { name: '로그아웃', exact: true }).click()
    await expect(other.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
    const checked = page.waitForResponse(response => response.url().endsWith('/api/v1/auth/me') && response.status() === 401)
    await page.bringToFront()
    // 헤드리스의 복귀 visibilitychange는 명시하고 실제 공유 쿠키·로그아웃·서버 응답을 사용한다.
    await page.evaluate(() => window.dispatchEvent(new Event('visibilitychange')))
    await checked
    await expect(page.getByRole('link', { name: '로그인하기', exact: true })).toBeVisible()
    await expect(page.getByText(memberName, { exact: true })).toHaveCount(0)
    await expect(page.getByRole('dialog')).toHaveCount(0)
    await expect(page.getByRole('button', { name: '검색', exact: true })).toHaveCount(0)
  } finally { await other.close() }
})
