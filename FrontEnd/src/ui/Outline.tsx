import { useEffect, useRef, useState } from 'react'
import { cx } from './cx'

export interface OutlineItem {
  /** id of the <Section id="..."> to jump to. */
  id: string
  label: string
}

/**
 * Sticky list of section links on the left of a long page, like the Google Docs outline.
 * A click scrolls smoothly to the section; while scrolling, the section at the top of the view is highlighted.
 */
export function Outline({ items, className }: { items: OutlineItem[]; className?: string }) {
  const [active, setActive] = useState(items[0]?.id)
  // The section last clicked. Near the bottom of the page a section can't scroll up to the top,
  // so the position alone would highlight the wrong one; the click wins until the user scrolls.
  const picked = useRef<string | null>(null)

  useEffect(() => {
    const scroller = document.querySelector('main')
    if (!scroller) return
    const update = () => {
      if (picked.current) return setActive(picked.current)
      const top = scroller.getBoundingClientRect().top + 96
      let current = items[0]?.id
      for (const item of items) {
        const el = document.getElementById(item.id)
        if (el && el.getBoundingClientRect().top <= top) current = item.id
      }
      // At the very bottom the last sections can't reach the top, so the last one wins.
      if (scroller.scrollTop + scroller.clientHeight >= scroller.scrollHeight - 4) current = items[items.length - 1]?.id
      setActive(current)
    }
    // Wheel, touch or keys = the user scrolls again: back to following the position.
    const release = () => {
      picked.current = null
    }
    const userInput = ['wheel', 'touchstart', 'keydown', 'mousedown'] as const
    update()
    scroller.addEventListener('scroll', update, { passive: true })
    userInput.forEach((e) => scroller.addEventListener(e, release, { passive: true }))
    return () => {
      scroller.removeEventListener('scroll', update)
      userInput.forEach((e) => scroller.removeEventListener(e, release))
    }
  }, [items])

  return (
    <nav aria-label="On this page" className={cx('sticky top-0 self-start pt-[92px]', className)}>
      <div className="mb-2 text-[11px] font-semibold tracking-wide text-muted uppercase">On this page</div>
      <ul className="space-y-0.5 border-l border-line">
        {items.map((item) => (
          <li key={item.id}>
            <a
              href={`#${item.id}`}
              onClick={(e) => {
                e.preventDefault()
                picked.current = item.id
                setActive(item.id)
                // Scrolls as far as the page allows; a section that can't reach the top stays highlighted anyway.
                document.getElementById(item.id)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
              }}
              className={cx(
                '-ml-px block border-l-2 py-1 pl-3 text-sm transition-colors',
                item.id === active ? 'border-brand-600 font-medium text-brand-700' : 'border-transparent text-muted hover:text-ink',
              )}
            >
              {item.label}
            </a>
          </li>
        ))}
      </ul>
    </nav>
  )
}

