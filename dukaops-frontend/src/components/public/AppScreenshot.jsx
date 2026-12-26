import './app-screenshot.css'

const screens = {
  dashboard: { image: 'dashboard', title: 'Dashboard', alt: 'DukaOps dashboard showing stock metrics, branch coverage, movement trends and inventory by category.', activity: 'Your operation, in focus' },
  movements: { image: 'stock-movements', title: 'Stock movements', alt: 'DukaOps Stock Movements page showing receipts, adjustments, branch locations and quantity changes.', activity: 'Follow every stock movement' },
  inventory: { image: 'inventory', title: 'Inventory overview', alt: 'DukaOps Inventory page showing product stock levels, reorder points, stock status and recent activity.', activity: 'A clear view of your inventory' },
}

export default function AppScreenshot({ screen = 'dashboard', priority = false }) {
  const preview = screens[screen] || screens.dashboard

  return <figure className={`product-shot product-shot--${screen}`}>
    <div className="product-shot__toolbar" aria-hidden="true">
      <div className="product-shot__window-dots"><i /><i /><i /></div>
      <span>DukaOps <b>/</b> {preview.title}</span>
      <span className="product-shot__status"><i /> Workspace</span>
    </div>
    <a className="product-shot__image-link" href={`/screenshots/${preview.image}.jpg`} target="_blank" rel="noopener noreferrer" aria-label={`Open full-size ${preview.title.toLowerCase()} screenshot (new tab)`}>
      <img className="product-shot__image" src={`/screenshots/${preview.image}.jpg`} alt={preview.alt} width="1265" height="712" loading={priority ? 'eager' : 'lazy'} fetchpriority={priority ? 'high' : 'auto'} decoding="async" />
    </a>
    <div className="product-shot__activity">
      <div className="product-shot__activity-copy"><span className="product-shot__activity-dot" aria-hidden="true" /><strong>{preview.activity}</strong><small>Receipts, adjustments and stock levels</small></div>
      <div className="product-shot__trend" aria-hidden="true">
        {screen === 'inventory' && <div className="product-shot__bars">{[28, 53, 38, 72, 48, 86, 61, 94, 70, 100].map((height, index) => <i key={index} style={{ height: `${height}%`, '--bar-delay': `${index * .45}s` }} />)}</div>}
        <svg viewBox="0 0 320 100" preserveAspectRatio="none"><path className="product-shot__area" d="M 4 94 L 34 79 L 58 86 L 88 63 L 115 73 L 146 47 L 174 58 L 206 32 L 232 43 L 263 18 L 289 28 L 316 6 L 316 100 L 4 100 Z" /><path className="product-shot__line" pathLength="1" d="M 4 94 L 34 79 L 58 86 L 88 63 L 115 73 L 146 47 L 174 58 L 206 32 L 232 43 L 263 18 L 289 28 L 316 6" /></svg>
      </div>
    </div>
    <figcaption className="product-shot__caption"><span>Actual DukaOps screen · Demonstration data</span><a href={`/screenshots/${preview.image}.jpg`} target="_blank" rel="noopener noreferrer" aria-label={`View full-size ${preview.title.toLowerCase()} screenshot (new tab)`}>View full-size ↗</a></figcaption>
  </figure>
}
