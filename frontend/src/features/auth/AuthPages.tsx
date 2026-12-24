import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useForm } from 'react-hook-form'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router'
import { authApi, AuthApiError } from './api'
import { loginSchema, signupSchema, type SignupInput } from './schema'
import { replaceSession, useSession } from './session'
import './auth.css'

type Mode = 'login' | 'signup'
const labels = { name: '이름', email: '이메일', password: '비밀번호', passwordConfirmation: '비밀번호 확인' } as const
function errorMessage(error: unknown) {
  return error instanceof AuthApiError ? error.message + (error.retryAfter ? ` ${error.retryAfter}초 후 다시 시도해 주세요.` : '')
    : '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'
}
export function AuthForm({ mode }: { mode: Mode }) {
  const signup = mode === 'signup'
  const navigate = useNavigate()
  const client = useQueryClient()
  const [complete, setComplete] = useState(false)
  const submitting = useRef(false)
  const heading = useRef<HTMLHeadingElement>(null)
  const { register, handleSubmit, setError, clearErrors, setFocus, reset, formState: { errors } } = useForm<SignupInput>({
    defaultValues: { name: '', email: '', password: '', passwordConfirmation: '' },
  })
  const mutation = useMutation({
    mutationFn: async (input: SignupInput) => signup ? authApi.signup(input) : authApi.login({ email: input.email, password: input.password }),
    retry: false,
    onSuccess: async (member) => {
      reset()
      if (signup) { setComplete(true); return }
      // 이전 계정의 개인정보가 담긴 진행 중 조회와 캐시도 모두 폐기한다.
      await replaceSession(client, member)
      navigate('/account')
    },
    onError: (error) => {
      if (error instanceof AuthApiError) {
        for (const field of error.fields) {
          if (field.field in labels) setError(field.field as keyof SignupInput, { message: field.message })
        }
      }
    },
    onSettled: () => { submitting.current = false },
  })
  useEffect(() => { if (complete) heading.current?.focus() }, [complete])
  const submit = (event: FormEvent<HTMLFormElement>) => { void handleSubmit((raw) => {
    if (submitting.current) return
    clearErrors(); mutation.reset()
    const result = signup ? signupSchema.safeParse(raw) : loginSchema.safeParse({ email: raw.email, password: raw.password })
    if (!result.success) {
      for (const issue of result.error.issues) {
        const name = issue.path[0] as keyof SignupInput
        if (name in labels) setError(name, { message: issue.message })
      }
      const first = result.error.issues[0]?.path[0] as keyof SignupInput
      if (first in labels) setFocus(first)
      return
    }
    submitting.current = true
    mutation.mutate({ ...raw, ...result.data })
  })(event) }
  if (complete) return <main className="auth-page"><section className="auth-panel">
    <h1 ref={heading} tabIndex={-1}>가입이 완료되었습니다</h1>
    <p>등록한 이메일로 로그인해 주세요.</p><Link className="auth-primary" to="/login">로그인하기</Link>
  </section></main>
  const fields: (keyof SignupInput)[] = signup ? ['name', 'email', 'password', 'passwordConfirmation'] : ['email', 'password']
  return <main className="auth-page"><section className="auth-panel" aria-labelledby="auth-title">
    <Link to="/" className="auth-brand">StudyRoom</Link>
    <h1 id="auth-title">{signup ? '회원가입' : '로그인'}</h1>
    <p>{signup ? '계정을 만들고 나에게 맞는 스터디룸을 예약하세요.' : '다음 공부 시간을 준비하세요.'}</p>
    <form onSubmit={submit} noValidate aria-busy={mutation.isPending}>
      <fieldset disabled={mutation.isPending}>
        <legend className="auth-sr-only">{signup ? '회원가입 정보' : '로그인 정보'}</legend>
        {fields.map(name => <div className="auth-field" key={name}>
          <label htmlFor={`auth-${name}`}>{labels[name]}</label>
          <input id={`auth-${name}`} {...register(name)} required
            type={name.includes('password') ? 'password' : name === 'email' ? 'email' : 'text'}
            autoComplete={name === 'email' ? 'username' : name === 'name' ? 'name' : signup ? 'new-password' : 'current-password'}
            autoCapitalize="none" spellCheck={false} aria-invalid={Boolean(errors[name])}
            aria-describedby={[name === 'password' && signup ? 'auth-password-hint' : '', errors[name] ? `auth-${name}-error` : ''].filter(Boolean).join(' ') || undefined} />
          {name === 'password' && signup && <p className="auth-hint" id="auth-password-hint">12자 이상, UTF-8 72바이트 이하. 한글은 보통 1자에 3바이트입니다.</p>}
          {errors[name] && <p className="auth-error" id={`auth-${name}-error`}>{errors[name]?.message}</p>}
        </div>)}
        {mutation.isError && <p className="auth-error" role="alert">{errorMessage(mutation.error)}</p>}
        <button className="auth-primary" type="submit">{mutation.isPending ? '처리 중…' : signup ? '회원가입' : '로그인'}</button>
      </fieldset>
    </form>
    <p className="auth-switch">{signup ? '이미 계정이 있나요? ' : '아직 계정이 없나요? '}
      <Link to={signup ? '/login' : '/signup'}>{signup ? '로그인하기' : '회원가입하기'}</Link></p>
  </section></main>
}
export function AccountPage() {
  const session = useSession()
  const client = useQueryClient()
  const navigate = useNavigate()
  const logout = useMutation({ mutationFn: () => authApi.logout(), retry: false,
    onSuccess: async () => {
      await replaceSession(client, null); navigate('/login')
    },
    onError: async error => {
      if (error instanceof AuthApiError && error.status === 401) {
        await replaceSession(client, null)
      }
    },
  })
  return <main className="auth-page"><section className="auth-panel"><h1>내 계정</h1>
    {session.isPending ? <p role="status">계정 정보를 확인하고 있습니다.</p>
      : session.isError ? <><p role="alert">{errorMessage(session.error)}</p><button onClick={() => void session.refetch()}>다시 확인</button></>
      : !session.data ? <><p>로그인 후 계정 정보를 확인할 수 있습니다.</p><Link to="/login">로그인하기</Link></>
      : <><dl className="auth-profile"><dt>이름</dt><dd>{session.data.name}</dd><dt>이메일</dt><dd>{session.data.email}</dd>
        <dt>계정 유형</dt><dd>{session.data.role === 'ADMIN' ? '운영자' : '일반 회원'}</dd></dl>
        <button className="auth-primary" disabled={logout.isPending} onClick={() => logout.mutate()}>{logout.isPending ? '로그아웃 중…' : '로그아웃'}</button>
        {logout.isError && <p role="alert" className="auth-error">{errorMessage(logout.error)}</p>}</>}
  </section></main>
}
export function AuthNavigation() {
  const session = useSession()
  return <header className="auth-nav"><Link to="/" className="auth-brand">StudyRoom</Link><nav aria-label="계정 메뉴">
    {session.isPending ? <span role="status">계정 확인 중</span> : session.isError ? <Link to="/account">계정 다시 확인</Link> : session.data
      ? <><Link to="/my-reservations">내 예약</Link>{session.data.role === 'ADMIN' && <><Link to="/admin/rooms">스터디룸 관리</Link><Link to="/admin/closures">운영 제한</Link></>}<Link to="/account">내 계정</Link></> : <><Link to="/login">로그인</Link><Link to="/signup">회원가입</Link></>}
  </nav></header>
}
