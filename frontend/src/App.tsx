import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import type { Session } from './api/client'
import Layout from './components/Layout'
import ApiDocs from './pages/ApiDocs'
import AuditLogs from './pages/AuditLogs'
import History from './pages/History'
import Home from './pages/Home'
import Login from './pages/Login'
import Me from './pages/Me'
import Members from './pages/Members'
import Notifications from './pages/Notifications'
import Schedules from './pages/Schedules'
import ServerStatus from './pages/ServerStatus'
import Settlements from './pages/Settlements'
import Simulation from './pages/Simulation'
import Train, { TrainForAdmin } from './pages/Train'
import Transfer from './pages/Transfer'
import { afterLogin, withNext } from './next'
import { useSession } from './session'

/** 로그인하지 않았으면 로그인한 뒤 돌아올 주소를 들고 로그인 화면으로 보낸다. role이 없으면 회원과 관리자가 모두 들어온다. */
function Only({ role }: { role?: Session['role'] }) {
  const session = useSession()
  const { pathname, search } = useLocation()
  if (!session) return <Navigate to={withNext('/login', pathname + search)} replace />
  return !role || session.role === role ? <Layout session={session} /> : <Navigate to={afterLogin(session.role, '')} replace />
}

export default function App() {
  const session = useSession()
  const { search } = useLocation()
  const home = <Navigate to={session ? afterLogin(session.role, search) : '/login'} replace />
  return (
    <Routes>
      <Route path="/login" element={session ? home : <Login key="login" />} />
      {/* 체험 중에는 바로 가입할 수 있다. 가입하면 체험 대신 새 계정으로 로그인된다. */}
      <Route path="/signup" element={session && !session.trial ? home : <Login key="signup" signup />} />
      <Route element={<Only role="MEMBER" />}>
        <Route path="/" element={<Home />} />
        <Route path="/transfer" element={<Transfer />} />
        <Route path="/schedules" element={<Schedules />} />
        <Route path="/history" element={<History />} />
        <Route path="/notifications" element={<Notifications />} />
        <Route path="/me" element={<Me />} />
      </Route>
      <Route element={<Only />}>
        <Route path="/train" element={session?.role === 'ADMIN' ? <TrainForAdmin trial={!!session.trial} /> : <Train />} />
      </Route>
      <Route element={<Only role="ADMIN" />}>
        <Route path="/admin/members" element={<Members />} />
        <Route path="/admin/settlements" element={<Settlements />} />
        <Route path="/admin/simulation" element={<Simulation />} />
        <Route path="/admin/audit-logs" element={<AuditLogs />} />
        <Route path="/admin/server-status" element={<ServerStatus />} />
        <Route path="/admin/api-docs" element={<ApiDocs />} />
      </Route>
      <Route path="*" element={home} />
    </Routes>
  )
}
