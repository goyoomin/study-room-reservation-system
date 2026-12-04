import assert from 'node:assert/strict'
import { mkdir, mkdtemp, rm } from 'node:fs/promises'
import { createServer as createHttpServer, get } from 'node:http'
import { join } from 'node:path'
import { after, before, test } from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { build, createServer as createViteServer, preview } from 'vite'

const base = '/jupyter/user/test/proxy/absolute/5173/'
const environmentKeys = ['JUPYTERHUB_SERVICE_PREFIX', 'DEV_API_PROXY_TARGET', 'DEV_ALLOWED_HOST']
const previousEnvironment = Object.fromEntries(environmentKeys.map((key) => [key, process.env[key]]))
let backend
let vite
let origin

function statusForHost(host) {
  return new Promise((resolve, reject) => {
    get(origin + base, { headers: { host } }, (response) => {
      response.resume()
      resolve(response.statusCode)
    }).on('error', reject)
  })
}

before(async () => {
  backend = createHttpServer((req, res) => {
    res.writeHead(200, { 'Content-Type': 'text/plain' })
    res.end(req.url)
  })
  await new Promise((resolve) => backend.listen(0, '127.0.0.1', resolve))
  process.env.JUPYTERHUB_SERVICE_PREFIX = '/jupyter/user/test/'
  process.env.DEV_API_PROXY_TARGET = `http://127.0.0.1:${backend.address().port}`
  process.env.DEV_ALLOWED_HOST = 'studyroom.example'
  vite = await createViteServer({
    configFile: './vite.config.ts',
    logLevel: 'silent',
    server: { host: '127.0.0.1', port: 0, strictPort: false, hmr: false },
  })
  await vite.listen()
  origin = `http://127.0.0.1:${vite.httpServer.address().port}`
})

after(async () => {
  if (vite) await vite.close()
  if (backend?.listening) await new Promise((resolve) => backend.close(resolve))
  for (const key of environmentKeys) {
    if (previousEnvironment[key] === undefined) delete process.env[key]
    else process.env[key] = previousEnvironment[key]
  }
})

test('주피터랩 경로의 HTML과 개발 스크립트가 같은 접두사를 사용한다', async () => {
  const response = await fetch(origin + base)
  assert.equal(response.status, 200)
  const html = await response.text()
  assert.ok(html.includes(`${base}@vite/client`))
  assert.ok(html.includes(`${base}src/main.tsx`))
  assert.equal((await fetch(origin + base + 'src/main.tsx')).status, 200)
})

test('허용된 호스트만 허용하고 API 경로와 쿼리를 서버로 전달한다', async () => {
  assert.equal(await statusForHost('studyroom.example'), 200)
  assert.equal(await statusForHost('other.example'), 403)
  const response = await fetch(origin + base + 'api/v1/probe?value=1')
  assert.equal(await response.text(), '/api/v1/probe?value=1')
})

test('기본 화면과 없는 경로 안내가 하위 기본 경로에서 렌더링된다', async () => {
  const { App } = await vite.ssrLoadModule('/src/app/App.tsx')
  const render = (path) => renderToStaticMarkup(
    React.createElement(MemoryRouter, { basename: base, initialEntries: [base + path] }, React.createElement(App)),
  )
  assert.match(render(''), /스터디룸 예약 및 운영 관리 서비스/)
  assert.match(render('missing'), /페이지를 찾을 수 없습니다/)
})

test('주피터 환경 변수가 있어도 일반 로컬 preview에서 빌드 자산을 읽는다', async () => {
  const tempRoot = join(process.cwd(), 'node_modules', '.tmp')
  await mkdir(tempRoot, { recursive: true })
  const outDir = await mkdtemp(join(tempRoot, 'studyroom-preview-'))
  let previewServer
  try {
    await build({ configFile: './vite.config.ts', logLevel: 'silent', build: { outDir, emptyOutDir: true } })
    previewServer = await preview({
      configFile: './vite.config.ts',
      logLevel: 'silent',
      build: { outDir },
      preview: { host: '127.0.0.1', port: 0, strictPort: false },
    })
    const previewOrigin = `http://127.0.0.1:${previewServer.httpServer.address().port}`
    const response = await fetch(`${previewOrigin}/`)
    assert.equal(response.status, 200)
    const html = await response.text()
    const script = html.match(/src="(\/assets\/[^\"]+\.js)"/)
    assert.ok(script, '일반 로컬 경로의 빌드 스크립트가 필요합니다')
    const scriptResponse = await fetch(previewOrigin + script[1])
    assert.equal(scriptResponse.status, 200)
    assert.match(scriptResponse.headers.get('content-type') ?? '', /javascript/)
  } finally {
    if (previewServer) await new Promise((resolve, reject) => previewServer.httpServer.close((error) => error ? reject(error) : resolve()))
    await rm(outDir, { recursive: true, force: true })
  }
})
