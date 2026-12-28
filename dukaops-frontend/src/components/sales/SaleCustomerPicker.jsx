import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Search, UserRound, X } from 'lucide-react'
import { api } from '../../services/api'

export default function SaleCustomerPicker({ branchId, selected, onChange, disabled }) {
  const [search, setSearch] = useState(''), [page, setPage] = useState(0)
  const term = search.trim()
  const result = useQuery({ queryKey: ['pos-customer-search', branchId, term, page], queryFn: () => api.saleCustomers({ branchId, search: term, page }), enabled: Boolean(branchId) && term.length >= 2 && !selected })
  return <section className="sale-customer-picker" aria-label="Sale customer">
    <div className="sale-customer-heading"><strong><UserRound size={16}/> Customer <span>Optional</span></strong><small>{selected ? 'This sale will appear in their purchase history.' : 'Leave unselected for a walk-in sale.'}</small></div>
    {selected ? <div className="sale-customer-selected"><div><strong>{selected.name}</strong><small>{selected.phone || 'No phone recorded'}</small></div><button type="button" disabled={disabled} onClick={() => onChange(null)} aria-label="Remove selected customer"><X size={17}/></button></div> : <>
      <label className="sale-customer-search"><Search size={16}/><input aria-label="Search sale customer" maxLength={150} disabled={!branchId || disabled} placeholder={branchId ? 'Search name or phone (at least 2 characters)' : 'Choose a branch before searching customers'} value={search} onChange={event => { setSearch(event.target.value); setPage(0) }}/></label>
      {branchId && term.length >= 2 && <div className="sale-customer-results">
        {result.isFetching && <p role="status">Searching customers…</p>}
        {result.isError && <p role="alert">Couldn’t load customers. <button type="button" onClick={() => result.refetch()}>Try again</button></p>}
        {result.data && !result.isError && !result.isFetching && <>{result.data.content.length ? result.data.content.map(customer => <button className="sale-customer-option" type="button" key={customer.id} disabled={disabled} onClick={() => onChange(customer)}><strong>{customer.name}</strong><small>{customer.phone || 'No phone recorded'}</small></button>) : <p>No active customers found. You can continue as a walk-in.</p>}{result.data.totalPages > 1 && <div className="customer-pager"><button type="button" disabled={!page || disabled} onClick={() => setPage(value => value - 1)}>Previous</button><span>Page {page + 1} of {result.data.totalPages}</span><button type="button" disabled={page + 1 >= result.data.totalPages || disabled} onClick={() => setPage(value => value + 1)}>Next</button></div>}</>}
      </div>}
    </>}
  </section>
}
