import { expect, it } from 'vitest'
import { loginSchema, signupSchema } from './schema'

it('유니코드 이메일의 대소문자 정규화는 서버 DB가 최종 판정한다', () => {
  const parsed = loginSchema.parse({ email: '\tİ@example.test\u3000', password: 'Test-only-pass' })
  expect(parsed.email).toBe('İ@example.test') // JS lowercase는 i+결합점, DB lower와 달라질 수 있다.
})
it('문자 수는 코드포인트, 암호 상한은 UTF8 바이트로 검증한다', () => {
  const input = { name: '😀😀', email: 'member@example.test', password: '가'.repeat(24), passwordConfirmation: '가'.repeat(24) }
  expect(signupSchema.safeParse(input).success).toBe(true)
  expect(signupSchema.safeParse({ ...input, password: '가'.repeat(25), passwordConfirmation: '가'.repeat(25) }).success).toBe(false)
})
