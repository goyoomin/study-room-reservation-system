import { Link, Route, Routes } from 'react-router'

function HomePage() {
  return (
    <main>
      <h1>StudyRoom</h1>
      <p>스터디룸 예약 및 운영 관리 서비스</p>
    </main>
  )
}

function NotFoundPage() {
  return (
    <main>
      <h1>페이지를 찾을 수 없습니다</h1>
      <Link to="/">처음으로 돌아가기</Link>
    </main>
  )
}

export function App() {
  return (
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
