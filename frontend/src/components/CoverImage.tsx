import { useState } from 'react'

/**
 * Cover photo of an event or tour. Organizers may leave it empty or paste a link that later
 * breaks, so a branded placeholder with the title stands in instead of a broken image icon.
 */
export default function CoverImage({ src, alt, className, lazy = true }: { src?: string; alt: string; className: string; lazy?: boolean }) {
  const [failed, setFailed] = useState(false)
  if (!src || failed) {
    return (
      <div
        role="img"
        aria-label={alt}
        className={`${className} flex items-center justify-center bg-gradient-to-br from-brand-600 to-indigo-400 p-4`}
      >
        <span className="line-clamp-2 text-center text-sm font-semibold text-white/90">{alt}</span>
      </div>
    )
  }
  return <img src={src} alt={alt} className={`${className} bg-slate-200 object-cover`} loading={lazy ? 'lazy' : undefined} onError={() => setFailed(true)} />
}
