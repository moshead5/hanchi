import type { ReactNode } from 'react'
import Sea from './Sea'

export default function AdminTitle({ title, about, children }: { title: string; about: string; children?: ReactNode }) {
  return (
    <Sea waves={40} className="shrink-0">
      <div className="relative mx-auto flex max-w-290 flex-wrap items-end justify-between gap-x-8 gap-y-4 px-6 pt-6 pb-9 lg:items-center lg:pt-4 lg:pb-7">
        <div className="min-w-0 flex-[1_1_420px]">
          <h1 className="text-[34px] leading-tight font-bold lg:text-[28px]">{title}</h1>
          <p className="mt-2 text-foam lg:mt-1 lg:text-[15px]">{about}</p>
        </div>
        {children}
      </div>
    </Sea>
  )
}
