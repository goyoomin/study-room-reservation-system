import { expect, it } from 'vitest'
import { loginSchema, signupSchema } from './schema'

it('유니코드 이메일의 대소문자 정규화는 서버 DB가 최종 판정한다', () => {
  const parsed = loginSchema.parse({ email: '\tİ@example.test\u3000', password: 'Test-only-pass' })
  expect(parsed.email).toBe('İ@example.test') // JS lowercase는 i+결합점, DB lower와 달라질 수 있다.
})
it('문자 수는 코드포인트, 암호 상한은 UTF8 바이트로 검증한다', () => {
  const input = { name: '😀😀', email: 'member@example.test', password: '가'.repeat(23) + 'Aa1', passwordConfirmation: '가'.repeat(23) + 'Aa1' }
  expect(signupSchema.safeParse(input).success).toBe(true)
  expect(signupSchema.safeParse({ ...input, password: '가'.repeat(25), passwordConfirmation: '가'.repeat(25) }).success).toBe(false)
})

const signup = (value: string) => ({ name: '가상회원', email: 'member@example.test', password: value, passwordConfirmation: value })
it.each(['Abcdef12', 'Abcdef!@', 'abcdef1!', 'ABCDEF1!', 'Abcd12!@'])('세 종류의8자리 암호로 가입할 수 있다: %s', value => {
  expect(signupSchema.safeParse(signup(value)).success).toBe(true)
})
it.each(['abcdefghijkl', 'ABCDEFGHIJKL', '123456789012', '!@#$%^&*()_+', 'Abcdefghijkl',
  'abcdef123456', 'ABCDEF123456', 'abcdef!@#$%^', 'ABCDEF!@#$%^', '123456!@#$%^',
  'Aa            ', 'Aa가가가가가가가가가가가가', 'Aa😀😀😀😀😀😀😀😀😀😀'])('길어도 두 종류 이하의 암호는 거절한다: %s', value => {
  expect(signupSchema.safeParse(signup(value)).success).toBe(false)
})
it('모든 ASCII기호를 세번째 종류로 인정하고 공백은 원문 그대로 비교한다', () => {
  for (let code = 0x21; code <= 0x7e; code++) {
    if (/[A-Za-z0-9]/.test(String.fromCharCode(code))) continue
    expect(signupSchema.safeParse(signup('Abcdefg' + String.fromCharCode(code))).success).toBe(true)
  }
  const value = ' Abcdef12! '
  expect(signupSchema.parse(signup(value)).password).toBe(value)
  expect(signupSchema.safeParse({ ...signup(value), passwordConfirmation: value.trim() }).success).toBe(false)
})
it('코드포인트 최소8자와UTF8 72바이트 경계를 각각 검증한다', () => {
  expect(signupSchema.safeParse(signup('Abcd12!')).success).toBe(false)
  expect(signupSchema.safeParse(signup('😀😀😀Aa1')).success).toBe(false)
  expect(signupSchema.safeParse(signup('😀😀😀abcA1')).success).toBe(true)
  const boundary = '가'.repeat(23) + 'Aa1'
  expect(new TextEncoder().encode(boundary)).toHaveLength(72)
  expect(signupSchema.safeParse(signup(boundary)).success).toBe(true)
  expect(signupSchema.safeParse(signup(boundary + 'a')).success).toBe(false)
})
it.each(['a', 'legacy-lowercase-password', '가'.repeat(24), ' old password '])('기존 로그인은 새 가입 복잡도를 강제하지 않는다: %s', value => {
  expect(loginSchema.parse({ email: 'member@example.test', password: value }).password).toBe(value)
})
