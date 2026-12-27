import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, ArrowRight, ArrowRightLeft, CheckCircle2, PackageCheck, Plus, Search, Send, Trash2 } from 'lucide-react'
import { api } from '../services/api'
import { businessAdmin } from '../services/permissions'
import CrudModal from '../components/ui/CrudModal'
import StatusBadge from '../components/ui/StatusBadge'
import { useFeedback } from '../components/ui/FeedbackProvider'

const statuses = { REQUESTED: 'Awaiting approval', APPROVED: 'Ready to dispatch', IN_TRANSIT: 'In transit', PARTIAL: 'Part received', RECEIVED: 'Received', CANCELLED: 'Cancelled' }
const events = { REQUESTED: 'Transfer requested', APPROVED: 'Transfer approved', DISPATCHED: 'Stock dispatched', RECEIVED: 'Delivery received', CANCELLED: 'Transfer cancelled' }
const inTransit = status => ['IN_TRANSIT', 'PARTIAL'].includes(status)
const number = value => Number(value || 0).toLocaleString(undefined, { maximumFractionDigits: 3 })
const date = value => value ? new Date(value).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }) : '—'
const shortId = id => `TR-${id.slice(0, 8).toUpperCase()}`
function State({ status }) { return <StatusBadge tone={status === 'CANCELLED' ? 'danger' : status === 'RECEIVED' ? 'success' : 'warning'}>{statuses[status]}</StatusBadge> }

export default function TransfersTab({ account }) {
  const client = useQueryClient(), feedback = useFeedback()
  const [branchId, setBranch] = useState(''), [status, setStatus] = useState(''), [search, setSearch] = useState(''), [page, setPage] = useState(0)
  const [selected, setSelected] = useState(null), [modal, setModal] = useState(null), [saving, setSaving] = useState(false), [error, setError] = useState('')
  const [form, setForm] = useState({}), [key, setKey] = useState('')
  const options = useQuery({ queryKey: ['transfer-options', ''], queryFn: () => api.transferOptions() })
  const source = useQuery({ queryKey: ['transfer-options', form.sourceBranchId || ''], queryFn: () => api.transferOptions(form.sourceBranchId), enabled: modal === 'create' && Boolean(form.sourceBranchId) })
  const list = useQuery({ queryKey: ['transfers', { branchId, status, search, page }], queryFn: () => api.transfers({ branchId, status, search, page }) })
  const detail = useQuery({ queryKey: ['transfer', selected], queryFn: () => api.transfer(selected), enabled: Boolean(selected) })
  const order = detail.data, permissions = order?.permissions || {}
  const sources = options.data?.sourceBranches || [], destinations = options.data?.destinationBranches || []
  const products = source.data?.products || []
  const canCreate = sources.length > 0 && destinations.length > 1
  const open = action => {
    setKey(crypto.randomUUID()); setError(''); setModal(action)
    if (action === 'create') setForm({ sourceBranchId: sources[0]?.id || '', destinationBranchId: '', reference: '', notes: '', items: [{ productId: '', quantity: '' }] })
    if (action === 'receive') setForm({ notes: '', items: order.items.filter(item => Number(item.received) < Number(item.quantity)).map(item => ({ ...item, amount: '' })) })
  }
  const close = () => { if (!saving) { setModal(null); setError('') } }
  const refresh = () => Promise.all(['transfers', 'transfer', 'transfer-options', 'inventory', 'stock-movements', 'dashboard', 'report', 'category-inventory'].map(queryKey => client.invalidateQueries({ queryKey: [queryKey] })))
  const submit = async event => {
    event.preventDefault(); setSaving(true); setError('')
    try {
      let result
      if (modal === 'create') result = await api.createTransfer({ ...form, requestKey: key })
      if (modal === 'approve') result = await api.approveTransfer(selected, { requestKey: key })
      if (modal === 'dispatch') result = await api.dispatchTransfer(selected, { requestKey: key })
      if (modal === 'cancel') result = await api.cancelTransfer(selected, { requestKey: key })
      if (modal === 'receive') {
        const items = form.items.filter(item => Number(item.amount) > 0).map(item => ({ productId: item.productId, quantity: item.amount }))
        if (!items.length) throw new Error('Enter a received quantity for at least one product.')
        result = await api.receiveTransfer(selected, { requestKey: key, notes: form.notes, items })
      }
      client.setQueryData(['transfer', result.id], result); setSelected(result.id); setModal(null)
      feedback.success(modal === 'dispatch' ? 'Stock dispatched. It is now in transit.' : modal === 'receive' ? 'Delivery received and destination stock updated.' : modal === 'approve' ? 'Transfer approved for dispatch.' : modal === 'cancel' ? 'Transfer cancelled.' : 'Transfer request created. An owner or administrator can approve it.')
      await refresh()
    } catch (failure) { setError(failure.message) } finally { setSaving(false) }
  }
  const changeItem = (index, field, value) => setForm(current => ({ ...current, items: current.items.map((item, i) => i === index ? { ...item, [field]: value } : item) }))
  const changeSource = value => setForm(current => ({ ...current, sourceBranchId: value, destinationBranchId: current.destinationBranchId === value ? '' : current.destinationBranchId, items: [{ productId: '', quantity: '' }] }))
  const filter = (setter, value) => { setter(value); setPage(0) }
  const titles = { create: 'Request transfer', approve: 'Approve transfer', dispatch: 'Dispatch stock', receive: 'Receive transfer', cancel: 'Cancel transfer' }

  return <section className="transfers-page">
    <header className="transfer-heading"><div><p className="eyebrow">BRANCH OPERATIONS</p><h1><ArrowRightLeft size={24}/> Transfers</h1><p>Move stock between branches with approval, dispatch, and confirmed receiving.</p></div>{!selected && <button className="primary-btn" disabled={!canCreate} onClick={() => open('create')}><Plus size={16}/> Request transfer</button>}</header>
    {!businessAdmin(account?.role) && <div className="role-scope-note">Transfers involving your assigned branches. Dispatch from a source branch you manage; receive into a destination branch you manage. Owner or Admin approval is required.</div>}
    {selected ? <>
      <button className="transfer-back" onClick={() => setSelected(null)}><ArrowLeft size={16}/> Back to transfers</button>
      {detail.isPending && <p role="status">Loading transfer…</p>}
      {detail.isError && <ErrorMessage text="We couldn’t load this transfer." retry={() => detail.refetch()}/>}
      {order && !detail.isError && <>
        <div className="transfer-heading"><div><h2>{shortId(order.id)}</h2><State status={order.status}/></div><div className="transfer-actions">
          {permissions.canApprove && <button className="primary-btn" onClick={() => open('approve')}><CheckCircle2 size={16}/> Approve</button>}
          {permissions.canDispatch && <button className="primary-btn" onClick={() => open('dispatch')}><Send size={16}/> Dispatch</button>}
          {permissions.canReceive && <button className="primary-btn" onClick={() => open('receive')}><PackageCheck size={16}/> Receive</button>}
          {permissions.canCancel && <button className="secondary-btn" onClick={() => open('cancel')}>Cancel transfer</button>}
        </div></div>
        <div className="transfer-route"><div><span>From</span><strong>{order.sourceBranchName}</strong></div><ArrowRight size={22}/><div><span>To</span><strong>{order.destinationBranchName}</strong></div></div>
        <div className="transfer-meta"><span>Reference <strong>{order.reference || '—'}</strong></span><span>Requested <strong>{date(order.createdAt)}</strong></span><span>Updated <strong>{date(order.updatedAt)}</strong></span></div>
        {inTransit(order.status) && <div className="transfer-notice">Dispatched stock is excluded from available stock until the destination receives it. Outstanding quantities remain in transit.</div>}
        <div className="transfer-card"><div className="table-responsive"><table className="transfer-table"><thead><tr><th>Product</th><th>Transfer quantity</th><th>Received</th><th>In transit</th></tr></thead><tbody>{order.items.map(item => <tr key={item.productId}><td><strong>{item.productName}</strong><small>{item.sku}</small></td><td>{number(item.quantity)}</td><td>{number(item.received)}</td><td>{inTransit(order.status) ? number(Math.max(0, Number(item.quantity) - Number(item.received))) : '—'}</td></tr>)}</tbody></table></div></div>
        {order.notes && <div className="transfer-note"><strong>Request notes</strong><p>{order.notes}</p></div>}
        <div className="transfer-card transfer-history"><h3>Transfer history</h3>{order.events.map((item, index) => <div className="transfer-event" key={index}><span><strong>{events[item.kind]}</strong><small>{item.performedBy}{item.lineCount > 0 ? ` · ${item.lineCount} product ${item.lineCount === 1 ? 'line' : 'lines'}` : ''}</small>{item.notes && <p>{item.notes}</p>}</span><time>{date(item.createdAt)}</time></div>)}</div>
      </>}
    </> : <>
      {options.isError && <ErrorMessage text="Couldn’t load branch choices." retry={() => options.refetch()}/>}
      {options.data && !canCreate && <div className="transfer-notice">A transfer needs two active branches and access to an active source branch. Ask your owner or administrator to check branch access.</div>}
      <div className="transfer-summary"><Summary label="Awaiting approval" value={list.data?.summary.awaitingApproval ?? '—'}/><Summary label="Transfers in transit" value={list.data?.summary.inTransit ?? '—'}/><Summary label="Completed transfers" value={list.data?.summary.completed ?? '—'}/></div>
      <div className="transfer-filters"><label className="transfer-search"><Search size={16}/><input aria-label="Search transfers" placeholder="Search branches, reference, or transfer ID" value={search} onChange={event => filter(setSearch, event.target.value)}/></label><select aria-label="Transfer branch" value={branchId} onChange={event => filter(setBranch, event.target.value)}><option value="">All accessible branches</option>{sources.map(branch => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select><select aria-label="Transfer status" value={status} onChange={event => filter(setStatus, event.target.value)}><option value="">All statuses</option>{Object.entries(statuses).map(([value, label]) => <option value={value} key={value}>{label}</option>)}</select></div>
      {list.isPending && <div className="transfer-empty" role="status">Loading transfers…</div>}
      {list.isError && <ErrorMessage text="We couldn’t load transfers." retry={() => list.refetch()}/>}
      {list.data && !list.isError && <div className="transfer-card">{list.data.content.length ? <div className="table-responsive"><table className="transfer-table"><thead><tr><th>Transfer</th><th>From</th><th>To</th><th>Status</th><th>Action</th></tr></thead><tbody>{list.data.content.map(item => <tr key={item.id}><td><strong>{shortId(item.id)}</strong><small>{date(item.createdAt)}</small></td><td>{item.sourceBranchName}</td><td>{item.destinationBranchName}</td><td><State status={item.status}/></td><td><button className="row-action" aria-label={`Open ${shortId(item.id)}`} onClick={() => setSelected(item.id)}>Open</button></td></tr>)}</tbody></table></div> : <div className="transfer-empty">{branchId || status || search ? 'No transfers match these filters.' : 'No transfers yet. Request a transfer to move stock between branches.'}</div>}<div className="transfer-pagination"><span>{list.data.totalElements} transfers · Page {page + 1} of {Math.max(1, list.data.totalPages)}</span><button disabled={!page} onClick={() => setPage(value => value - 1)}>Previous</button><button disabled={page + 1 >= list.data.totalPages} onClick={() => setPage(value => value + 1)}>Next</button></div></div>}
    </>}
    {modal && <div className="transfer-modal"><CrudModal title={titles[modal]} description={modal === 'create' ? 'Requests need approval. Stock is checked again and deducted only at dispatch.' : modal === 'receive' ? 'Enter only quantities arriving now. Leave other items blank.' : undefined} onClose={close} onSubmit={submit} busy={saving} error={error} submitLabel={modal === 'create' ? 'Submit request' : modal === 'receive' ? 'Receive stock' : modal === 'approve' ? 'Approve transfer' : modal === 'dispatch' ? 'Dispatch stock' : 'Cancel transfer'}>
      <fieldset disabled={saving} className="transfer-fields">
      {modal === 'create' && <>
        <div className="crud-form-grid"><Field label="Source branch"><select required value={form.sourceBranchId} onChange={event => changeSource(event.target.value)}><option value="">Choose source</option>{sources.map(branch => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></Field><Field label="Destination branch"><select required value={form.destinationBranchId} onChange={event => setForm({ ...form, destinationBranchId: event.target.value })}><option value="">Choose destination</option>{destinations.filter(branch => branch.id !== form.sourceBranchId).map(branch => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></Field></div>
        {source.isFetching && <p role="status">Loading available source stock…</p>}
        {source.isError && <ErrorMessage text="Couldn’t load source stock." retry={() => source.refetch()}/>}
        {source.data && !products.length && <div className="transfer-notice">This branch has no active products with available stock.</div>}
        <div className="transfer-line-heading"><h3>Products to move</h3><button type="button" className="row-action" disabled={form.items.length >= 100} onClick={() => setForm({ ...form, items: [...form.items, { productId: '', quantity: '' }] })}><Plus size={14}/> Add product</button></div>
        {form.items.map((item, index) => <div className="transfer-line" key={index}><Field label={`Product ${index + 1}`}><select required value={item.productId} onChange={event => changeItem(index, 'productId', event.target.value)}><option value="">Choose product</option>{products.filter(product => product.productId === item.productId || !form.items.some(line => line.productId === product.productId)).map(product => <option key={product.productId} value={product.productId}>{product.productName} ({product.sku}) · {number(product.available)} available</option>)}</select></Field><Field label="Quantity"><input required type="number" min="0.001" step="0.001" max={products.find(product => product.productId === item.productId)?.available || '99999999999.999'} value={item.quantity} onChange={event => changeItem(index, 'quantity', event.target.value)}/></Field><button className="transfer-remove" type="button" disabled={form.items.length === 1} aria-label={`Remove product ${index + 1}`} onClick={() => setForm({ ...form, items: form.items.filter((_, i) => i !== index) })}><Trash2 size={16}/></button></div>)}
        <Field label="Reference (optional)"><input maxLength={100} value={form.reference} onChange={event => setForm({ ...form, reference: event.target.value })}/></Field><Field label="Request notes (optional)"><textarea maxLength={2000} value={form.notes} onChange={event => setForm({ ...form, notes: event.target.value })}/></Field>
      </>}
      {modal === 'receive' && <>{form.items.map((item, index) => <div className="transfer-receive-line" key={item.productId}><div><strong>{item.productName}</strong><small>{number(Number(item.quantity) - Number(item.received))} in transit · {item.sku}</small></div><Field label="Receiving now"><input type="number" min="0.001" step="0.001" max={(Number(item.quantity) - Number(item.received)).toFixed(3)} value={item.amount} onChange={event => changeItem(index, 'amount', event.target.value)}/></Field></div>)}<Field label="Delivery notes (optional)"><textarea maxLength={2000} placeholder="Note any shortages or delivery details." value={form.notes} onChange={event => setForm({ ...form, notes: event.target.value })}/></Field><p className="transfer-form-note">Only received quantities enter destination stock. Any outstanding quantity remains in transit.</p></>}
      {modal === 'approve' && <p>Approve <strong>{shortId(order.id)}</strong> from {order.sourceBranchName} to {order.destinationBranchName}? Approval does not reserve or move stock.</p>}
      {modal === 'dispatch' && <><p>Dispatch <strong>{shortId(order.id)}</strong> from {order.sourceBranchName} to {order.destinationBranchName}?</p><div className="transfer-notice">The full transfer quantities will leave source stock and remain in transit until received. Dispatch cannot be cancelled.</div><ul>{order.items.map(item => <li key={item.productId}>{item.productName}: {number(item.quantity)}</li>)}</ul></>}
      {modal === 'cancel' && <p>Cancel <strong>{shortId(order.id)}</strong>? No stock will move. This action cannot be reversed.</p>}
      </fieldset>
    </CrudModal></div>}
  </section>
}
function Field({ label, children }) { return <label className="crud-field"><span>{label}</span>{children}</label> }
function Summary({ label, value }) { return <div><span>{label}</span><strong>{value}</strong></div> }
function ErrorMessage({ text, retry }) { return <div className="transfer-error" role="alert">{text} <button type="button" onClick={retry}>Try again</button></div> }
