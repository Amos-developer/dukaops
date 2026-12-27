import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, PackageCheck, Plus, Search, Trash2, Wallet } from 'lucide-react'
import { api } from '../services/api'
import { canManagePurchases } from '../services/permissions'
import CrudModal from '../components/ui/CrudModal'
import StatusBadge from '../components/ui/StatusBadge'
import { useFeedback } from '../components/ui/FeedbackProvider'

const labels = { ORDERED: 'Ordered', PARTIAL: 'Part received', RECEIVED: 'Received', CANCELLED: 'Cancelled' }
const number = value => Number(value || 0).toLocaleString(undefined, { maximumFractionDigits: 3 })
const money = value => Number(value || 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const shortId = id => `PO-${id.slice(0, 8).toUpperCase()}`
const rows = value => Array.isArray(value) ? value : value?.content || []
const date = value => value ? new Date(value.length === 10 ? `${value}T00:00:00` : value).toLocaleDateString() : '—'
function State({ status }) { return <StatusBadge tone={status === 'CANCELLED' ? 'danger' : status === 'RECEIVED' ? 'success' : 'warning'}>{labels[status]}</StatusBadge> }

export default function PurchasesTab({ account }) {
  const admin = canManagePurchases(account?.role)
  const client = useQueryClient(), feedback = useFeedback()
  const [branchId, setBranch] = useState(''), [status, setStatus] = useState(''), [search, setSearch] = useState(''), [page, setPage] = useState(0)
  const [selected, setSelected] = useState(null), [modal, setModal] = useState(null), [saving, setSaving] = useState(false), [error, setError] = useState('')
  const [form, setForm] = useState({}), [key, setKey] = useState('')
  const branches = useQuery({ queryKey: ['workspace-branches', account?.tenantId], queryFn: () => api.branches(account.tenantId), enabled: Boolean(account?.tenantId) })
  const preferences = useQuery({ queryKey: ['settings', 'preferences'], queryFn: () => api.settings('preferences') })
  const currency = preferences.data?.currency || 'TZS'
  const list = useQuery({ queryKey: ['purchases', { branchId, status, search, page }], queryFn: () => api.purchases({ branchId, status, search, page }) })
  const details = useQuery({ queryKey: ['purchase', selected], queryFn: () => api.purchase(selected), enabled: Boolean(selected) })
  const suppliers = useQuery({ queryKey: ['purchase-suppliers'], queryFn: () => api.contacts('suppliers', { status: 'ACTIVE' }), enabled: admin && modal === 'create' })
  const products = useQuery({ queryKey: ['purchase-products'], queryFn: api.products, enabled: admin && modal === 'create' })
  const order = details.data
  const activeProducts = rows(products.data).filter(item => item.status === 'ACTIVE')
  const availableBranches = rows(branches.data).filter(item => item.status === 'ACTIVE')
  const close = () => { if (!saving) { setModal(null); setError('') } }
  const open = action => {
    setKey(crypto.randomUUID()); setError(''); setModal(action)
    if (action === 'create') setForm({ branchId: branchId || availableBranches[0]?.id || '', supplierId: '', reference: '', notes: '', dueDate: '', items: [{ productId: '', quantity: '', unitCost: '' }] })
    if (action === 'receive') setForm({ items: order.items.filter(item => Number(item.received) < Number(item.quantity)).map(item => ({ ...item, amount: '' })) })
    if (action === 'pay') setForm({ amount: '', method: 'CASH', reference: '' })
  }
  const refresh = async () => {
    await Promise.all(['purchases', 'purchase', 'inventory', 'stock-movements', 'dashboard', 'reports', 'category-inventory'].map(queryKey => client.invalidateQueries({ queryKey: [queryKey] })))
  }
  const submit = async event => {
    event.preventDefault(); setError(''); setSaving(true)
    try {
      let result
      if (modal === 'create') result = await api.createPurchase({ ...form, requestKey: key, dueDate: form.dueDate || null, items: form.items.map(item => ({ productId: item.productId, quantity: item.quantity, unitCost: item.unitCost })) })
      if (modal === 'receive') {
        const items = form.items.filter(item => Number(item.amount) > 0).map(item => ({ productId: item.productId, quantity: item.amount }))
        if (!items.length) throw new Error('Enter a received quantity for at least one product.')
        result = await api.receivePurchase(selected, { requestKey: key, items })
      }
      if (modal === 'pay') result = await api.payPurchase(selected, { ...form, requestKey: key })
      if (modal === 'cancel') result = await api.cancelPurchase(selected)
      client.setQueryData(['purchase', result.id], result); setSelected(result.id); setModal(null)
      feedback.success(modal === 'receive' ? 'Delivery received and inventory updated.' : modal === 'pay' ? 'Supplier payment recorded.' : modal === 'cancel' ? 'Purchase cancelled.' : 'Purchase order created.')
      await refresh()
    } catch (failure) { setError(failure.message) } finally { setSaving(false) }
  }
  const changeItem = (index, field, value) => setForm(current => ({ ...current, items: current.items.map((item, i) => i === index ? { ...item, [field]: value } : item) }))
  const filter = (setter, value) => { setter(value); setPage(0) }
  const modalTitles = { create: 'New purchase', receive: 'Receive delivery', pay: 'Record payment', cancel: 'Cancel purchase' }

  return <div className="purchases-workspace">
    {!admin && <div className="role-scope-note">View purchases and receive deliveries for your assigned branches. Orders and payments are managed by your owner or administrator.</div>}
    {selected ? <>
      <button className="back-link" onClick={() => setSelected(null)}><ArrowLeft size={16}/> Back to purchases</button>
      {details.isPending && <p role="status">Loading purchase…</p>}
      {details.isError && <div className="purchase-error" role="alert">We couldn’t load this purchase. <button onClick={() => details.refetch()}>Try again</button></div>}
      {order && !details.isError && <>
        <div className="purchase-heading"><div><h2>{shortId(order.id)}</h2><p>{order.supplierName} · {order.branchName}</p><State status={order.status}/></div><div className="purchase-actions">
          {['ORDERED', 'PARTIAL'].includes(order.status) && <button className="contacts-primary" onClick={() => open('receive')}><PackageCheck size={16}/> Receive</button>}
          {admin && order.status !== 'CANCELLED' && Number(order.balance) > 0 && <button className="contacts-outline" onClick={() => open('pay')}><Wallet size={16}/> Record payment</button>}
          {admin && order.status === 'ORDERED' && Number(order.paid) === 0 && <button className="contacts-outline" onClick={() => open('cancel')}>Cancel order</button>}
        </div></div>
        <div className="purchase-summary"><Summary label={`Order total (${currency})`} value={money(order.total)}/><Summary label={`Paid (${currency})`} value={money(order.paid)}/><Summary label={`Balance (${currency})`} value={money(order.balance)}/></div>
        <div className="purchase-meta"><span>Reference <strong>{order.reference || '—'}</strong></span><span>Created <strong>{date(order.createdAt)}</strong></span><span>Payment due <strong>{date(order.dueDate)}</strong></span></div>
        <div className="contacts-card purchase-table"><div className="table-responsive"><table className="contacts-table"><thead><tr><th>Product</th><th>Ordered</th><th>Received</th><th>Unit cost ({currency})</th><th>Total ({currency})</th></tr></thead><tbody>{order.items.map(item => <tr key={item.productId}><td><strong>{item.productName}</strong><small>{item.sku}</small></td><td>{number(item.quantity)}</td><td>{number(item.received)} / {number(item.quantity)}</td><td>{money(item.unitCost)}</td><td>{money(item.lineTotal)}</td></tr>)}</tbody></table></div></div>
        {order.notes && <div className="purchase-note"><strong>Notes</strong><p>{order.notes}</p></div>}
        <div className="contacts-card purchase-history"><h3>Delivery & payment history</h3>{order.events.length ? order.events.map((item, i) => <div className="purchase-event" key={i}><span>{item.kind === 'RECEIPT' ? 'Delivery received' : `${money(item.amount)} ${currency} · ${item.method.replaceAll('_', ' ')}`}<small>{item.performedBy}{item.reference ? ` · ${item.reference}` : ''}</small></span><time>{date(item.createdAt)}</time></div>) : <p>No deliveries or payments recorded yet.</p>}</div>
      </>}
    </> : <>
      <div className="purchase-heading"><div><h2>Purchases</h2><p>Order stock, receive deliveries, and track what you owe.</p></div>{admin && <button className="contacts-primary" onClick={() => open('create')}><Plus size={16}/> New purchase</button>}</div>
      <div className="purchase-summary"><Summary label="Purchases in this view" value={list.data?.totalElements ?? '—'}/><Summary label={`Order value (${currency})`} value={list.data ? money(list.data.summary.orderedValue) : '—'}/><Summary label={`Outstanding (${currency})`} value={list.data ? money(list.data.summary.outstanding) : '—'}/></div>
      <div className="purchase-filters"><label className="contacts-search"><Search size={16}/><input aria-label="Search purchases" placeholder="Search supplier, reference, or order ID" value={search} onChange={event => filter(setSearch, event.target.value)}/></label><select aria-label="Purchase branch" value={branchId} onChange={event => filter(setBranch, event.target.value)}><option value="">All accessible branches</option>{rows(branches.data).map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select><select aria-label="Purchase status" value={status} onChange={event => filter(setStatus, event.target.value)}><option value="">All statuses</option>{Object.entries(labels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></div>
      {list.isPending && <div className="contacts-state" role="status">Loading purchases…</div>}
      {list.isError && <div className="purchase-error" role="alert">We couldn’t load purchases. <button onClick={() => list.refetch()}>Try again</button></div>}
      {!list.isPending && !list.isError && <div className="contacts-card purchase-table">{list.data.content.length ? <div className="table-responsive"><table className="contacts-table"><thead><tr><th>Purchase</th><th>Supplier / branch</th><th>Status</th><th>Total ({currency})</th><th>Balance ({currency})</th><th>Action</th></tr></thead><tbody>{list.data.content.map(item => <tr key={item.id}><td><strong>{shortId(item.id)}</strong><small>{date(item.createdAt)}</small></td><td><strong>{item.supplierName}</strong><small>{item.branchName}</small></td><td><State status={item.status}/></td><td>{money(item.total)}</td><td>{money(item.balance)}</td><td><button className="row-action" onClick={() => setSelected(item.id)} aria-label={`Open ${shortId(item.id)}`}>Open</button></td></tr>)}</tbody></table></div> : <div className="contacts-state">{search || status || branchId ? 'No purchases match these filters.' : admin ? 'No purchases yet. Create an order to start tracking supplier deliveries.' : 'No purchases for your assigned branches yet.'}</div>}<div className="purchase-pagination"><span>{list.data.totalElements} purchases · Page {page + 1} of {Math.max(1, list.data.totalPages)}</span><button disabled={!page} onClick={() => setPage(value => value - 1)}>Previous</button><button disabled={page + 1 >= list.data.totalPages} onClick={() => setPage(value => value + 1)}>Next</button></div></div>}
    </>}
    {modal && <div className="purchase-modal"><CrudModal title={modalTitles[modal]} description={modal === 'create' ? 'Stock is updated only when a delivery is received.' : modal === 'receive' ? 'Enter only the quantities arriving in this delivery. Leave other items blank.' : modal === 'pay' ? 'Record a payment already made to the supplier.' : 'This will close the order without changing stock.'} onClose={close} onSubmit={submit} error={error} busy={saving} submitLabel={modal === 'receive' ? 'Receive stock' : modal === 'pay' ? 'Save payment' : modal === 'cancel' ? 'Cancel order' : 'Create purchase'}>
      <fieldset disabled={saving} className="purchase-fields">
      {modal === 'create' && <>
        {(suppliers.isPending || products.isPending || branches.isPending) && <p role="status">Loading suppliers and products…</p>}
        {(suppliers.isError || products.isError || branches.isError) && <p role="alert">Couldn’t load order options. Close this form and try again.</p>}
        <div className="crud-form-grid"><Field label="Supplier"><select required value={form.supplierId} onChange={event => setForm({ ...form, supplierId: event.target.value })}><option value="">Choose supplier</option>{rows(suppliers.data).map(item => <option key={item.id} value={item.id}>{item.businessName}</option>)}</select></Field><Field label="Receiving branch"><select required value={form.branchId} onChange={event => setForm({ ...form, branchId: event.target.value })}><option value="">Choose branch</option>{availableBranches.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></Field><Field label="Supplier reference (optional)"><input maxLength={100} value={form.reference} onChange={event => setForm({ ...form, reference: event.target.value })}/></Field><Field label="Payment due (optional)"><input type="date" value={form.dueDate} onChange={event => setForm({ ...form, dueDate: event.target.value })}/></Field></div>
        <div className="purchase-line-heading"><h3>Products</h3><button type="button" className="row-action" disabled={form.items.length >= 100} onClick={() => setForm({ ...form, items: [...form.items, { productId: '', quantity: '', unitCost: '' }] })}><Plus size={14}/> Add product</button></div>
        {form.items.map((item, index) => <div className="purchase-line" key={index}><Field label={`Product ${index + 1}`}><select required value={item.productId} onChange={event => changeItem(index, 'productId', event.target.value)}><option value="">Choose product</option>{activeProducts.filter(product => product.id === item.productId || !form.items.some(line => line.productId === product.id)).map(product => <option key={product.id} value={product.id}>{product.name} ({product.sku})</option>)}</select></Field><Field label="Quantity"><input required type="number" min="0.001" max="999999999.999" step="0.001" value={item.quantity} onChange={event => changeItem(index, 'quantity', event.target.value)}/></Field><Field label={`Unit cost (${currency})`}><input required type="number" min="0" max="9999999999.99" step="0.01" value={item.unitCost} onChange={event => changeItem(index, 'unitCost', event.target.value)}/></Field><button className="purchase-remove" type="button" disabled={form.items.length === 1} aria-label={`Remove product ${index + 1}`} onClick={() => setForm({ ...form, items: form.items.filter((_, i) => i !== index) })}><Trash2 size={16}/></button></div>)}
        <Field label="Notes (optional)"><textarea maxLength={2000} value={form.notes} onChange={event => setForm({ ...form, notes: event.target.value })}/></Field>
      </>}
      {modal === 'receive' && form.items.map((item, index) => <div className="purchase-receive-line" key={item.productId}><div><strong>{item.productName}</strong><small>{number(Number(item.quantity) - Number(item.received))} remaining · {item.sku}</small></div><Field label="Receiving now"><input type="number" min="0.001" max={(Number(item.quantity) - Number(item.received)).toFixed(3)} step="0.001" value={item.amount} onChange={event => changeItem(index, 'amount', event.target.value)}/></Field></div>)}
      {modal === 'pay' && <><p>Outstanding: <strong>{money(order.balance)} {currency}</strong></p><div className="crud-form-grid"><Field label={`Amount (${currency})`}><input required type="number" min="0.01" max={order.balance} step="0.01" value={form.amount} onChange={event => setForm({ ...form, amount: event.target.value })}/></Field><Field label="Payment method"><select value={form.method} onChange={event => setForm({ ...form, method: event.target.value })}><option value="CASH">Cash</option><option value="MOBILE_MONEY">Mobile money</option><option value="BANK">Bank</option></select></Field></div><Field label="Payment reference (optional)"><input maxLength={100} value={form.reference} onChange={event => setForm({ ...form, reference: event.target.value })}/></Field></>}
      {modal === 'cancel' && <p>Cancel <strong>{shortId(order.id)}</strong> from {order.supplierName}? This action cannot be reversed.</p>}
      </fieldset>
    </CrudModal></div>}
  </div>
}
function Field({ label, children }) { return <label className="crud-field"><span>{label}</span>{children}</label> }
function Summary({ label, value }) { return <div className="purchase-summary-item"><span>{label}</span><strong>{value}</strong></div> }
