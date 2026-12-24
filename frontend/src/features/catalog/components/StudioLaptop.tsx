import { memo, type MouseEvent } from 'react'

const keys = [
  'esc F1 F2 F3 F4 F5 F6 F7 F8 F9 F10 F11 F12 ◉',
  '~ 1 2 3 4 5 6 7 8 9 0 − + ⌫',
  'tab Q W E R T Y U I O P [ ] |',
  'caps A S D F G H J K L : " enter',
  'shift Z X C V B N M , . / shift',
  'fn ctrl alt ⌘ _ ⌘ alt ← ↕ →',
]

const Keyboard = memo(function Keyboard() {
  return (
    <div className="laptop-base" aria-hidden="true">
      <div className="laptop-keyboard">
        {keys.map(row => (
          <div key={row}>
            {row.split(' ').map((key, i) => (
              <span key={i} style={{ flexGrow: key === '_' ? 6 : key.length > 2 ? 1.6 : 1 }}>
                {key === '_' ? '' : key}
              </span>
            ))}
          </div>
        ))}
      </div>
      <div className="laptop-touchpad" />
      <div className="laptop-edge" />
      <div className="laptop-ports" />
    </div>
  )
})

function moveCamera(event: MouseEvent<HTMLDivElement>) {
  const scene = event.currentTarget
  const { left, top, width, height } = scene.getBoundingClientRect()
  scene.style.setProperty('--look-x', `${(event.clientX - left) / width * 5 - 2.5}deg`)
  scene.style.setProperty('--look-y', `${(event.clientY - top) / height * -4 + 2}deg`)
}

export function StudioLaptop({ sku, onNext }: { sku: string; onNext: () => void }) {
  return (
    <div
      className="studio-view"
      onMouseMove={moveCamera}
      onMouseLeave={({ currentTarget }) => {
        currentTarget.style.removeProperty('--look-x')
        currentTarget.style.removeProperty('--look-y')
      }}
    >
      <div className="laptop-scene">
        <div className="laptop-camera">
          <div className="laptop-body">
            <Keyboard />
            <button
              type="button"
              className="laptop-lid"
              onClick={onNext}
              title="Bấm màn hình để đổi mẫu laptop"
              aria-label={`Màn hình laptop ${sku}, chuyển sang mẫu tiếp theo`}
            >
              <span key={sku} className="laptop-display" />
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}
