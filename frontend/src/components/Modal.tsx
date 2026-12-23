import { type ReactNode, useLayoutEffect, useRef } from 'react'

/** 화면 위에 뜨는 창. Esc나 바깥을 누르면 닫히고, 닫히면 초점이 열었던 버튼으로 돌아간다. */
export default function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)

  useLayoutEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])

  return (
    <dialog
      ref={ref}
      aria-labelledby="modal-title"
      onClose={(e) => !e.currentTarget.open && onClose()}
      onMouseDown={(e) => {
        if (e.target !== e.currentTarget) return
        e.preventDefault() // 누른 자리로 초점이 옮겨 가지 않게 한다.
        onClose()
      }}
      className="rise m-auto w-[min(500px,calc(100%-32px))] overscroll-contain rounded-sm bg-white text-ink backdrop:bg-deep/70"
    >
      {/* 안쪽을 감싸야 여백을 눌렀을 때 바깥을 누른 것으로 보지 않는다. */}
      <div className="flex flex-col gap-5 px-[clamp(20px,5vw,32px)] py-7">
        <h2 id="modal-title" className="text-2xl leading-snug font-bold">
          {title}
        </h2>
        {children}
      </div>
    </dialog>
  )
}
