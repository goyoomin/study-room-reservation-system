import { z } from 'zod'

// 서버 TextNormalizer/DB 함수와 동일한 Unicode17 White_Space 25자. 암호에는 적용하지 않는다.
export const trimBoundaryWhitespace = (value: string) => value.replace(/^[\t\n\v\f\r \u0085\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+|[\t\n\v\f\r \u0085\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+$/g, '')
const length = (value: string) => [...value].length
const email = z.string().transform(trimBoundaryWhitespace)
  .refine(value => length(value) <= 254 && /^[^\s@]+@[^\s@]+$/.test(value), '이메일을 확인해 주세요.')
const password = (minimum: number) => z.string().refine(value => length(value) >= minimum && new TextEncoder().encode(value).length <= 72,
  `비밀번호는 ${minimum}자 이상, UTF-8 72바이트 이하로 입력해 주세요.`)
const passwordKinds = (value: string) => [/[a-z]/, /[A-Z]/, /[0-9]/, /[\x21-\x2f\x3a-\x40\x5b-\x60\x7b-\x7e]/].filter(kind => kind.test(value)).length
const signupPassword = z.string().refine(value => length(value) >= 8 && new TextEncoder().encode(value).length <= 72 && passwordKinds(value) >= 3,
  '비밀번호는 8자 이상, 영문 대문자·소문자·숫자·특수문자 중 3종류 이상, UTF-8 72바이트 이하로 입력해 주세요.')
export const loginSchema = z.object({ email, password: password(1) }).strict()
export const signupSchema = z.object({
  name: z.string().transform(trimBoundaryWhitespace).refine(value => length(value) >= 2 && length(value) <= 50, '이름은 2~50자로 입력해 주세요.'),
  email, password: signupPassword, passwordConfirmation: z.string(),
}).strict().refine(value => value.password === value.passwordConfirmation, { path: ['passwordConfirmation'], message: '비밀번호가 일치하지 않습니다.' })
export type LoginInput = z.infer<typeof loginSchema>
export type SignupInput = z.infer<typeof signupSchema>
export const memberSchema = z.object({
  id: z.string().regex(/^[1-9][0-9]*$/), name: z.string(), email: z.string(), role: z.enum(['USER', 'ADMIN']),
  createdAt: z.iso.datetime({ offset: true }), updatedAt: z.iso.datetime({ offset: true }),
}).strict()
export type Member = z.infer<typeof memberSchema>
