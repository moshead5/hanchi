import AdminTitle from '../components/AdminTitle'
import AuditList from '../components/AuditList'

export default function AuditLogs() {
  return (
    <>
      <AdminTitle title="감사 로그" about="관리자가 누구를, 언제, 왜 바꿨는지 남긴 기록입니다. 고치거나 지우는 기능은 없습니다." />
      <main className="mx-auto w-full max-w-290 px-6 pt-8 pb-14">
        <section aria-label="기록" className="border-t-2 border-ink">
          <AuditList />
        </section>
      </main>
    </>
  )
}
