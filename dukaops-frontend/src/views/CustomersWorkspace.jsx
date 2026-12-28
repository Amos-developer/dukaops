import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Building2, Link2, Mail, MapPin, Pencil, Phone, Plus, Search, Users } from 'lucide-react'
import { api } from '../services/api'
import { canManageCustomers } from '../services/permissions'
import CrudModal from '../components/ui/CrudModal'
import StatusBadge from '../components/ui/StatusBadge'
import { useFeedback } from '../components/ui/FeedbackProvider'
import '../styles/customers.css'

const empty = { name: '', phone: '', email: '', address: '', notes: '' }
const date = value => value ? new Date(value).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' }) : '—'
const number = value => Number(value || 0).toLocaleString()
function ContactState({ status }) { return <StatusBadge tone={status === 'ACTIVE' ? 'success' : 'warning'}>{status === 'ACTIVE' ? 'Active' : 'Inactive'}</StatusBadge> }
function SaleState({ status }) { return <StatusBadge tone={status === 'COMPLETED' ? 'success' : status === 'CANCELLED' ? 'danger' : 'warning'}>{status?.toLowerCase()}</StatusBadge> }

export default function CustomersWorkspace({ account, onSuppliers }) {
  const allowed = canManageCustomers(account?.role)
  const [params, setParams] = useSearchParams(), client = useQueryClient(), feedback = useFeedback()
  const selectedId = params.get('customerId') || ''
  const [search, setSearch] = useState(''), [status, setStatus] = useState(''), [sort, setSort] = useState('newest'), [page, setPage] = useState(0)
  const [historyPage, setHistoryPage] = useState(0), [historyStatus, setHistoryStatus] = useState('')
  const [modal, setModal] = useState(null), [form, setForm] = useState(empty), [editingId, setEditingId] = useState(null), [busy, setBusy] = useState(false), [error, setError] = useState('')
  const [linkSearch, setLinkSearch] = useState(''), [linkPage, setLinkPage] = useState(0), [selectedOrder, setSelectedOrder] = useState(null), [saleId, setSaleId] = useState(null)
  const preferences = useQuery({ queryKey: ['settings', 'preferences'], queryFn: () => api.settings('preferences'), enabled: allowed })
  const currency = preferences.data?.currency || 'TZS'
  const money = value => `${currency} ${Number(value || 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
  const summary = useQuery({ queryKey: ['customer-summary'], queryFn: api.customerSummary, enabled: allowed })
  const directory = useQuery({ queryKey: ['customer-directory', { search, status, sort, page }], queryFn: () => api.customers({ search, status, sort, page }), enabled: allowed && !selectedId })
  const details = useQuery({ queryKey: ['customer-details', selectedId], queryFn: () => api.customer(selectedId), enabled: allowed && Boolean(selectedId), retry: false })
  const history = useQuery({ queryKey: ['customer-history', selectedId, historyStatus, historyPage], queryFn: () => api.customerHistory(selectedId, { status: historyStatus, page: historyPage }), enabled: allowed && Boolean(selectedId) })
  const unlinked = useQuery({ queryKey: ['customer-unlinked-sales', linkSearch, linkPage], queryFn: () => api.unlinkedSales({ search: linkSearch, page: linkPage }), enabled: allowed && modal === 'link' })
  const sale = useQuery({ queryKey: ['customer-sale', saleId], queryFn: () => api.salesOrder(saleId), enabled: allowed && Boolean(saleId) })
  const customer = details.data
  const view = id => { setHistoryPage(0); setHistoryStatus(''); setParams(id ? { customerId: id } : {}) }
  const refresh = () => Promise.all(['customer-directory','customer-details','customer-summary','customer-history','customer-unlinked-sales','sales-orders','pos-customer-search','contacts','dashboard','report'].map(key => client.invalidateQueries({ queryKey: [key] })))
  const openCreate = () => { setForm(empty); setEditingId(null); setError(''); setModal('create') }
  const openEdit = item => { setForm({ name: item.name || '', phone: item.phone || '', email: item.email || '', address: item.address || '', notes: item.notes || '' }); setEditingId(item.id); setError(''); setModal('edit') }
  const openLink = () => { setSelectedOrder(null); setLinkSearch(''); setLinkPage(0); setError(''); setModal('link') }
  const close = () => { if (!busy) { setModal(null); setError('') } }
  const submit = async event => {
    event.preventDefault(); setBusy(true); setError('')
    try {
      if (modal === 'link') {
        if (!selectedOrder) throw new Error('Choose a sale that belongs to this customer.')
        await api.linkSaleCustomer(selectedOrder.id, customer.id)
        feedback.success('Sale linked to this customer. Purchase history has been updated.')
      } else {
        const saved = modal === 'create' ? await api.createContact('customers', form) : await api.updateContact('customers', editingId, form)
        feedback.success('Customer saved.'); if (modal === 'create') view(saved.id)
      }
      setModal(null); await refresh()
    } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  const toggle = async () => {
    setBusy(true)
    try { await api.updateContactStatus('customers', customer.id, customer.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'); await refresh(); feedback.success('Customer status updated.') }
    catch (failure) { feedback.error(failure.message) } finally { setBusy(false) }
  }
  const filter = (setter, value) => { setter(value); setPage(0) }
  if (!allowed) return null

  return <section className="contacts-page customers-workspace">
    {selectedId ? <>
      <button className="back-link" onClick={() => view('')}><ArrowLeft size={16}/> Back to customers</button>
      {details.isPending && <StateMessage>Loading customer…</StateMessage>}
      {details.isError && <Failure text="We couldn’t load this customer." retry={() => details.refetch()}/>}
      {customer && !details.isError && <>
        <div className="customer-heading"><div><p className="eyebrow">CUSTOMER PROFILE</p><h1>{customer.name}</h1><p>Contact details and linked sales across your branches.</p></div><div className="customer-actions"><button className="contacts-outline" disabled={busy} onClick={() => openEdit(customer)}><Pencil size={15}/> Edit customer</button><button className="contacts-primary" disabled={busy} onClick={openLink}><Link2 size={15}/> Link existing sale</button></div></div>
        <div className="customer-profile-card"><span className="customer-avatar">{customer.name.slice(0, 2).toUpperCase()}</span><div><strong>{customer.name}</strong><ContactState status={customer.status}/></div><div className="customer-contact-lines"><span><Phone size={15}/>{customer.phone || 'No phone recorded'}</span><span><Mail size={15}/>{customer.email || 'No email recorded'}</span><span><MapPin size={15}/>{customer.address || 'No address recorded'}</span></div></div>
        <div className="customer-stats"><Metric label="Linked orders" value={number(customer.totalOrders)} hint="All order statuses"/><Metric label="Completed purchases" value={number(customer.completedOrders)} hint="Successfully completed sales"/><Metric label="Total spending" value={money(customer.totalSpent)} hint="Completed linked sales only"/></div>
        <div className="customer-profile-meta"><div><span>Last purchase</span><strong>{date(customer.lastPurchaseAt)}</strong></div><div><span>Customer since</span><strong>{date(customer.createdAt)}</strong></div><button disabled={busy} onClick={toggle}>{customer.status === 'ACTIVE' ? 'Deactivate customer' : 'Reactivate customer'}</button></div>
        {customer.notes && <div className="customer-note"><strong>Notes</strong><p>{customer.notes}</p></div>}
        <div className="customer-history-heading"><div><h2>Purchase history</h2><p>Pending and cancelled orders remain visible; spending includes completed sales only.</p></div><select aria-label="Purchase history status" value={historyStatus} onChange={event => { setHistoryStatus(event.target.value); setHistoryPage(0) }}><option value="">All orders</option>{['COMPLETED','PENDING','CONFIRMED','CANCELLED'].map(value => <option key={value} value={value}>{value.toLowerCase()}</option>)}</select></div>
        {history.isPending && <StateMessage>Loading purchase history…</StateMessage>}
        {history.isError && <Failure text="We couldn’t load purchase history." retry={() => history.refetch()}/>}
        {history.data && !history.isError && <div className="contacts-card">{history.data.content.length ? <div className="table-responsive"><table className="customer-table"><thead><tr><th>Order</th><th>Date</th><th>Branch</th><th>Status</th><th>Total</th><th>Details</th></tr></thead><tbody>{history.data.content.map(order => <tr key={order.id}><td>#{order.id.slice(0, 8)}</td><td>{date(order.createdAt)}</td><td>{order.branchName}</td><td><SaleState status={order.status}/></td><td>{money(order.totalAmount)}</td><td><button className="row-action" onClick={() => setSaleId(order.id)} aria-label={`View sale ${order.id.slice(0, 8)}`}>View sale</button></td></tr>)}</tbody></table></div> : <StateMessage>{historyStatus ? 'No linked orders match this status.' : 'No sales linked yet. Select this customer at checkout or link an existing sale you recognise.'}</StateMessage>}<Pager page={historyPage} data={history.data} onPage={setHistoryPage} noun="orders"/></div>}
      </>}
    </> : <>
      <div className="customer-heading"><div><p className="eyebrow">CUSTOMER RELATIONSHIPS</p><h1>Customers</h1><p>Know your customers, follow their purchases, and see what they spend.</p></div><button className="contacts-primary" onClick={openCreate}><Plus size={16}/> Add customer</button></div>
      <div className="contacts-switcher"><button className="active"><Users size={15}/> Customers</button><button onClick={onSuppliers}><Building2 size={15}/> Suppliers</button></div>
      <div className="customer-stats"><Metric label="Customers" value={summary.data ? number(summary.data.totalCustomers) : '—'} hint="All customer records"/><Metric label="Active customers" value={summary.data ? number(summary.data.activeCustomers) : '—'} hint="Available at checkout"/><Metric label="Customer spending" value={summary.data ? money(summary.data.totalSpent) : '—'} hint="All completed linked sales"/></div>
      {summary.isError && <Failure text="We couldn’t load customer totals." retry={() => summary.refetch()}/>}
      <div className="customer-filters"><label className="customer-search"><Search size={16}/><input aria-label="Search customers" maxLength={254} placeholder="Search name, phone, or email" value={search} onChange={event => filter(setSearch, event.target.value)}/></label><select aria-label="Customer status" value={status} onChange={event => filter(setStatus, event.target.value)}><option value="">All statuses</option><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option></select><select aria-label="Sort customers" value={sort} onChange={event => filter(setSort, event.target.value)}><option value="newest">Newest first</option><option value="oldest">Oldest first</option><option value="name">Name A–Z</option><option value="spending">Highest spending</option></select></div>
      {directory.isPending && <StateMessage>Loading customers…</StateMessage>}
      {directory.isError && <Failure text="We couldn’t load customers." retry={() => directory.refetch()}/>}
      {directory.data && !directory.isError && <div className="contacts-card">{directory.data.content.length ? <div className="table-responsive"><table className="customer-table"><thead><tr><th>Customer</th><th>Contact</th><th>Orders</th><th>Total spent</th><th>Last purchase</th><th>Status</th><th>Actions</th></tr></thead><tbody>{directory.data.content.map(item => <tr key={item.id}><td><button className="customer-name-button" onClick={() => view(item.id)}><span>{item.name.slice(0, 2).toUpperCase()}</span><strong>{item.name}</strong></button></td><td>{item.phone || '—'}<small>{item.email || 'No email'}</small></td><td>{number(item.totalOrders)}</td><td><strong>{money(item.totalSpent)}</strong><small>Completed sales</small></td><td>{date(item.lastPurchaseAt)}</td><td><ContactState status={item.status}/></td><td><div className="customer-actions"><button className="row-action" onClick={() => view(item.id)} aria-label={`View ${item.name}`}>View</button><button className="row-action" onClick={() => openEdit(item)} aria-label={`Edit ${item.name}`}><Pencil size={14}/></button></div></td></tr>)}</tbody></table></div> : <StateMessage>{search || status ? 'No customers match these filters.' : 'No customers yet. Add a customer, then select them when completing a sale.'}</StateMessage>}<Pager page={page} data={directory.data} onPage={setPage} noun="customers"/></div>}
    </>}
    {modal && <div className="customer-modal"><CrudModal title={modal === 'link' ? 'Link an existing sale' : modal === 'create' ? 'Add customer' : 'Edit customer'} description={modal === 'link' ? `Choose an unlinked sale that you know belongs to ${customer?.name}.` : 'Keep customer details accurate for checkout and purchase history.'} onClose={close} onSubmit={submit} busy={busy} error={error} submitLabel={modal === 'link' ? 'Link sale to customer' : 'Save customer'}><fieldset disabled={busy} className="customer-fields">
      {modal === 'link' ? <>
        <label className="customer-search"><Search size={16}/><input aria-label="Search unlinked sales" maxLength={254} placeholder="Search sale ID, recorded name, or phone" value={linkSearch} onChange={event => { setLinkSearch(event.target.value); setLinkPage(0); setSelectedOrder(null) }}/></label>
        <p className="customer-form-note">Linking preserves the original recorded name and phone. Only completed sales contribute to spending.</p>
        {unlinked.isPending && <StateMessage>Loading unlinked sales…</StateMessage>}
        {unlinked.isError && <Failure text="We couldn’t load sales." retry={() => unlinked.refetch()}/>}
        {unlinked.data && !unlinked.isError && <>{unlinked.data.content.length ? unlinked.data.content.map(order => <label className={`customer-sale-choice ${selectedOrder?.id === order.id ? 'selected' : ''}`} key={order.id}><input required type="radio" name="link-order" value={order.id} checked={selectedOrder?.id === order.id} onChange={() => setSelectedOrder(order)}/><span><strong>#{order.id.slice(0, 8)} · {money(order.totalAmount)}</strong><small>{order.customerName || 'Walk-in customer'}{order.customerPhone ? ` · ${order.customerPhone}` : ''}</small><small>{order.branchName} · {date(order.createdAt)} · {order.status.toLowerCase()}</small></span></label>) : <StateMessage>No unlinked sales match this search.</StateMessage>}<Pager page={linkPage} data={unlinked.data} onPage={value => { setLinkPage(value); setSelectedOrder(null) }} noun="sales"/></>}
      </> : <div className="crud-form-grid"><Field label="Full name" full><input required maxLength={150} value={form.name} onChange={event => setForm({ ...form, name: event.target.value })}/></Field><Field label="Phone"><input type="tel" maxLength={40} value={form.phone} onChange={event => setForm({ ...form, phone: event.target.value })}/></Field><Field label="Email"><input type="email" maxLength={254} value={form.email} onChange={event => setForm({ ...form, email: event.target.value })}/></Field><Field label="Address" full><textarea maxLength={2000} value={form.address} onChange={event => setForm({ ...form, address: event.target.value })}/></Field><Field label="Notes" full><textarea maxLength={2000} value={form.notes} onChange={event => setForm({ ...form, notes: event.target.value })}/></Field></div>}
    </fieldset></CrudModal></div>}
    {saleId && <div className="customer-modal"><CrudModal title={`Sale #${saleId.slice(0, 8)}`} onClose={() => setSaleId(null)} onSubmit={event => { event.preventDefault(); setSaleId(null) }} submitLabel="Done">
      {sale.isPending && <StateMessage>Loading sale details…</StateMessage>}{sale.isError && <Failure text="We couldn’t load this sale." retry={() => sale.refetch()}/>}
      {sale.data && !sale.isError && <><div className="customer-sale-meta"><span>Recorded customer <strong>{sale.data.customerName || 'Walk-in customer'}</strong></span><span>Recorded phone <strong>{sale.data.customerPhone || '—'}</strong></span><span>Date <strong>{date(sale.data.createdAt)}</strong></span><span>Total <strong>{money(sale.data.totalAmount)}</strong></span></div><SaleState status={sale.data.status}/><div className="table-responsive"><table className="customer-table"><thead><tr><th>Product</th><th>Quantity</th><th>Unit price</th><th>Total</th></tr></thead><tbody>{sale.data.items.map((item, index) => <tr key={`${item.productId}-${index}`}><td>{item.productName}<small>{item.sku}</small></td><td>{number(item.quantity)}</td><td>{money(item.unitPrice)}</td><td>{money(item.lineTotal)}</td></tr>)}</tbody></table></div></>}
    </CrudModal></div>}
  </section>
}
function Field({ label, full, children }) { return <label className={`crud-field ${full ? 'full' : ''}`}><span>{label}</span>{children}</label> }
function Metric({ label, value, hint }) { return <div><span>{label}</span><strong>{value}</strong><small>{hint}</small></div> }
function StateMessage({ children }) { return <div className="customer-empty" role="status">{children}</div> }
function Failure({ text, retry }) { return <div className="customer-error" role="alert">{text} <button type="button" onClick={retry}>Try again</button></div> }
function Pager({ page, data, onPage, noun }) { const total = Math.max(1, data.totalPages || 0);return <div className="customer-pager"><span>{data.totalElements} {noun} · Page {page + 1} of {total}</span><button type="button" disabled={!page} onClick={() => onPage(page - 1)}>Previous</button><button type="button" disabled={page + 1 >= total} onClick={() => onPage(page + 1)}>Next</button></div> }
