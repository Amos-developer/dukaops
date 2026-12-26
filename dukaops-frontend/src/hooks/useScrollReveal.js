import { useLayoutEffect, useRef } from 'react'

export default function useScrollReveal() {
  const root = useRef(null)

  useLayoutEffect(() => {
    const container = root.current
    if (!container || !window.IntersectionObserver || !window.matchMedia) return

    const motion = window.matchMedia('(prefers-reduced-motion: reduce)')
    const targets = [...container.querySelectorAll('[data-scroll-reveal]')]
    const revealed = new WeakSet()
    let observer

    const reveal = target => {
      target.dataset.revealState = 'visible'
      revealed.add(target)
      observer?.unobserve(target)
    }

    const reset = () => {
      observer?.disconnect()
      targets.forEach(target => target.removeAttribute('data-reveal-state'))
    }

    const observe = () => {
      reset()
      if (motion.matches) return

      observer = new IntersectionObserver(entries => {
        entries.forEach(entry => {
          if (entry.isIntersecting) reveal(entry.target)
        })
      }, { threshold: 0.1, rootMargin: '0px 0px -24px 0px' })

      targets.forEach(target => {
        if (revealed.has(target)) return
        target.dataset.revealState = 'pending'
        observer.observe(target)
      })
    }

    const revealFocused = event => {
      const target = event.target.closest('[data-scroll-reveal]')
      if (target && container.contains(target)) reveal(target)
    }

    observe()
    motion.addEventListener?.('change', observe)
    container.addEventListener('focusin', revealFocused)

    return () => {
      reset()
      motion.removeEventListener?.('change', observe)
      container.removeEventListener('focusin', revealFocused)
    }
  }, [])

  return root
}
