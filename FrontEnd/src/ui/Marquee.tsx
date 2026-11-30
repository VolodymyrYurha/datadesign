import { useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import { cx } from './cx'

/**
 * One line of text that never wraps. When it is wider than its box it slowly slides to show the end, pauses,
 * and slides back (like a car radio display). Short text stays still. The full text is also the tooltip.
 *
 * `onHover`: only slide while the closest `.group` parent is hovered (for lists, where many moving rows are noisy).
 */
export function Marquee({
  children,
  className,
  onHover = false,
}: {
  children: ReactNode
  className?: string
  onHover?: boolean
}) {
  const outer = useRef<HTMLSpanElement>(null)
  const inner = useRef<HTMLSpanElement>(null)
  const [shift, setShift] = useState(0)

  useLayoutEffect(() => {
    const measure = () => {
      if (outer.current && inner.current) setShift(Math.max(0, inner.current.scrollWidth - outer.current.clientWidth))
    }
    measure()
    const ro = new ResizeObserver(measure)
    if (outer.current) ro.observe(outer.current)
    return () => ro.disconnect()
  }, [children])

  const style =
    shift > 0
      ? ({
          '--marquee-shift': `-${shift + 4}px`,
          '--marquee-duration': `${Math.max(6, shift / 12 + 4)}s`,
        } as CSSProperties)
      : undefined
  return (
    <span
      ref={outer}
      className={cx('block min-w-0 overflow-hidden whitespace-nowrap', shift > 0 && 'marquee-fade', className)}
      title={typeof children === 'string' ? children : undefined}
    >
      <span
        ref={inner}
        className={cx('inline-block', shift > 0 && (onHover ? 'marquee-on-hover' : 'marquee'))}
        style={style}
      >
        {children}
      </span>
    </span>
  )
}
