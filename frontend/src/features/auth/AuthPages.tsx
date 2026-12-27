import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useForm } from 'react-hook-form'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useLocation, useNavigate } from 'react-router'
import { authApi, AuthApiError } from './api'
import { loginSchema, signupSchema, type SignupInput } from './schema'
import { replaceSession, useSession } from './session'
import { StudyIcon } from '../../shared/StudyIcon'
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
  const [visiblePasswords, setVisiblePasswords] = useState<Partial<Record<keyof SignupInput, boolean>>>({})
  const submitting = useRef(false)
  const heading = useRef<HTMLHeadingElement>(null)
  const { register, handleSubmit, setError, clearErrors, setFocus, reset, formState: { errors } } = useForm<SignupInput>({
    defaultValues: { name: '', email: '', password: '', passwordConfirmation: '' },
  })
  const mutation = useMutation({
    mutationFn: async (input: SignupInput) => signup ? authApi.signup(input) : authApi.login({ email: input.email, password: input.password }),
    retry: false,
    onSuccess: async (member) => {
      reset(); setVisiblePasswords({})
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
  if (complete) return <main className="auth-page"><section className="auth-panel auth-status-card">
    <h1 ref={heading} tabIndex={-1}>가입이 완료되었습니다</h1>
    <p>등록한 이메일로 로그인해 주세요.</p><Link className="auth-primary" to="/login">로그인하기</Link>
  </section></main>
  const fields: (keyof SignupInput)[] = signup ? ['name', 'email', 'password', 'passwordConfirmation'] : ['email', 'password']
  return <main className="auth-page"><section className="auth-panel" aria-labelledby="auth-title">
    <div className="auth-intro"><h1 id="auth-title">{signup ? '회원가입' : '로그인'}</h1>
      <p>{signup ? '계정을 만들고 원하는 스터디룸을 예약하세요.' : '스터디룸 예약을 위해 로그인해 주세요.'}</p></div>
    <div className="auth-card">
      <nav className="auth-tabs" aria-label="인증 방식">
        <Link to="/login" aria-current={!signup ? 'page' : undefined}>로그인</Link>
        <Link to="/signup" aria-current={signup ? 'page' : undefined}>회원가입</Link>
      </nav>
      <form onSubmit={submit} noValidate aria-busy={mutation.isPending}>
        <fieldset disabled={mutation.isPending}>
          <legend className="auth-sr-only">{signup ? '회원가입 정보' : '로그인 정보'}</legend>
          {fields.map(name => <div className="auth-field" key={name}>
            <label htmlFor={'auth-' + name}>{labels[name]} <span className="required-mark" aria-hidden="true">*</span></label>
            <div className="auth-input-wrap">
              <input id={'auth-' + name} {...register(name)} required aria-label={labels[name]}
                type={name.includes('password') && !visiblePasswords[name] ? 'password' : name === 'email' ? 'email' : 'text'}
                placeholder={name === 'email' ? 'name@example.com' : name === 'name' ? '이름을 입력하세요' : name === 'passwordConfirmation' ? '비밀번호를 다시 입력하세요' : '비밀번호를 입력하세요'}
                autoComplete={name === 'email' ? 'username' : name === 'name' ? 'name' : signup ? 'new-password' : 'current-password'}
                autoCapitalize="none" spellCheck={false} aria-invalid={Boolean(errors[name])}
                className={name.includes('password') ? 'auth-password-input' : undefined}
                aria-describedby={[name === 'password' && signup ? 'auth-password-hint' : '', errors[name] ? 'auth-' + name + '-error' : ''].filter(Boolean).join(' ') || undefined} />
              {name.includes('password') && <button className="password-visibility" type="button"
                aria-label={labels[name] + (visiblePasswords[name] ? ' 숨기기' : ' 표시')} aria-pressed={Boolean(visiblePasswords[name])}
                onClick={() => setVisiblePasswords(value => ({ ...value, [name]: !value[name] }))}><StudyIcon name="eye" /></button>}
            </div>
            {name === 'password' && signup && <p className="auth-hint" id="auth-password-hint">8자 이상, 영문 대문자·소문자·숫자·특수문자 중 3종류 이상. UTF-8 72바이트 이하이며 한글은 보통 1자에 3바이트입니다.</p>}
            {errors[name] && <p className="auth-error" id={'auth-' + name + '-error'}>{errors[name]?.message}</p>}
          </div>)}
          {mutation.isError && <p className="auth-error auth-error-banner" role="alert">{errorMessage(mutation.error)}</p>}
          <button className="auth-primary" type="submit">{mutation.isPending ? '처리 중…' : signup ? '회원가입' : '로그인'}</button>
        </fieldset>
      </form>
    </div>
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
  return <main className="auth-page"><section className="auth-panel auth-status-card"><h1>내 계정</h1>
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
  const location = useLocation()
  const authPage = location.pathname === '/login' || location.pathname === '/signup'
  const adminView = location.pathname === '/admin/reservations' && session.data?.role === 'ADMIN'
  return <header className={`auth-nav${adminView ? ' admin-console-header' : ''}`}><div className="auth-nav-inner">
    <Link to="/" className="auth-brand"><span className="brand-mark"><StudyIcon name="book" width="18" height="18" /></span>StudyRoom</Link>{adminView && <span className="admin-console-badge">운영자 콘솔</span>}
    {!authPage && !adminView && <nav className="primary-nav" aria-label="주 메뉴"><Link to="/" aria-current={location.pathname === '/' ? 'page' : undefined}>스터디룸</Link></nav>}
    <nav className="account-nav" aria-label="계정 메뉴">
      {authPage ? <Link className="header-back" to="/"><StudyIcon name="left" width="14" height="14" />스터디룸 목록으로</Link>
        : session.isPending ? <span role="status">계정 확인 중</span> : session.isError ? <Link to="/account">계정 다시 확인</Link> : session.data
          ? <>{!adminView && <Link to="/my-reservations">내 예약</Link>}{adminView && <Link to="/">이용자 화면으로</Link>}{!adminView && session.data.role === 'ADMIN' && <><Link to="/admin/rooms">스터디룸 관리</Link><Link to="/admin/reservations">예약 현황</Link></>}{session.data.role === 'ADMIN' && <Link to="/admin/closures">운영 제한</Link>}<span className="member-greeting">{session.data.name} 님</span><Link className="account-link" to="/account">내 계정</Link></>
          : <span className="auth-menu-inline"><Link to="/login">로그인</Link><span aria-hidden="true">·</span><Link to="/signup">회원가입</Link></span>}
    </nav>
  </div></header>
}
