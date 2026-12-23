import type { ReactNode } from 'react'
import Sea from './Sea'

export default function AdminTitle({ title, about, children }: { title: string; about: string; children?: ReactNode }) {
  return (
    <Sea waves={56}>
      <div className="relative mx-auto flex max-w-290 flex-wrap items-end justify-between gap-x-8 gap-y-5 px-6 pt-7.5 pb-11">
        <div className="min-w-0 flex-[1_1_420px]">
          <h1 className="text-[34px] leading-tight font-bold">{title}</h1>
          <p className="mt-2 text-foam">{about}</p>
        </div>
        {children}
      </div>
    </Sea>
  )
}
