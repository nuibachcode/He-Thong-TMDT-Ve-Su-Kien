import { useEffect } from 'react'
import { useLocation, useNavigationType } from 'react-router-dom'

/**
 * A single-page app keeps the scroll position between routes, so opening another menu
 * would land in the middle of the new page. Jump to the top on every new page, except
 * when the user presses Back/Forward (the browser restores where they were) or the link
 * targets an anchor such as /events/abc#danh-gia, which may only appear once data loads.
 */
export default function ScrollToTop() {
  const { pathname, hash } = useLocation()
  const navigationType = useNavigationType()

  useEffect(() => {
    if (navigationType === 'POP') return
    window.scrollTo({ top: 0, left: 0, behavior: 'instant' })
    if (!hash) return

    const id = decodeURIComponent(hash.slice(1))
    let tries = 0
    const timer = window.setInterval(() => {
      const target = document.getElementById(id)
      if (target || ++tries > 30) {
        window.clearInterval(timer)
        target?.scrollIntoView({ behavior: 'smooth', block: 'start' })
      }
    }, 100)
    return () => window.clearInterval(timer)
  }, [pathname, hash, navigationType])

  return null
}
