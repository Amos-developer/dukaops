import './brand-logo.css'

export default function BrandLogo({ variant = 'default', iconOnly = false, size = 36, decorative = false, className = '' }) {
  const inverse = variant === 'inverse' ? '-inverse' : ''
  const asset = iconOnly ? 'dukaops-mark' : 'dukaops-logo'

  return <img
    className={`brand-logo${iconOnly ? ' brand-logo--symbol' : ''}${className ? ` ${className}` : ''}`}
    src={`/brand/${asset}${inverse}.svg`}
    alt={decorative ? '' : 'DukaOps'}
    width={iconOnly ? 112 : 414}
    height="120"
    style={{ '--brand-logo-height': `${size}px` }}
    decoding="async"
    draggable={false}
  />
}
