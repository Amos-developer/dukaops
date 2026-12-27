import { Plus, Search, SlidersHorizontal } from 'lucide-react'

export default function PageToolbar({ search, onSearch, filter, onFilter, actionLabel, onAction }) {
  return <div className="page-toolbar"><div className="module-search"><Search size={16} /><input value={search} onChange={(event) => onSearch(event.target.value)} placeholder="Search..." /></div>{(onFilter || actionLabel) && <div className="toolbar-actions">{onFilter && <button className="secondary-btn" onClick={onFilter}><SlidersHorizontal size={15} /> {filter || 'Filter'}</button>}{actionLabel && <button className="primary-btn" onClick={onAction}><Plus size={15} /> {actionLabel}</button>}</div>}</div>
}
