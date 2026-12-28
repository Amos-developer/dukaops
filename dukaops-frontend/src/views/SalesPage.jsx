import PaginatedTable from '../components/ui/PaginatedTable'
import { useMemo, useRef, useState } from 'react'
import SaleCustomerPicker from '../components/sales/SaleCustomerPicker'
import { canManageCustomers, canSelectSaleCustomer } from '../services/permissions'
import '../styles/customers.css'
import { Link } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowRight, Plus, Search } from 'lucide-react'
import { api } from '../services/api'



export default function SalesPage() {
  const [search, setSearch] = useState(''); const [status, setStatus] = useState(''); const [posOpen, setPosOpen] = useState(false); const [branchId, setBranchId] = useState(''); const [productId, setProductId] = useState(''); const [quantity, setQuantity] = useState('1'); const [paymentMethod, setPaymentMethod] = useState('CASH'); const [cart, setCart] = useState([]); const [checkoutError, setCheckoutError] = useState(''); const [checkoutBusy, setCheckoutBusy] = useState(false)
  const queryClient = useQueryClient()
  const [customer, setCustomer] = useState(null)
  const checkoutAttempt = useRef(null)
  const preferences = useQuery({ queryKey: ['settings', 'preferences'], queryFn: () => api.settings('preferences') })
  const money = value => `${preferences.data?.currency || 'TZS'} ${Number(value || 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
  const summary = useQuery({ queryKey: ['sales-summary'], queryFn: api.salesSummary })
  const orders = useQuery({ queryKey: ['sales-orders', search, status], queryFn: () => api.salesOrders({ search, status, size: 50 }) })
  const user = useQuery({ queryKey: ['sales-user'], queryFn: api.currentUser })
  const branches = useQuery({ queryKey: ['sales-branches', user.data?.tenantId], queryFn: () => api.branches(user.data.tenantId), enabled: Boolean(user.data?.tenantId) })
  const products = useQuery({ queryKey: ['sales-products'], queryFn: api.products })
  const branchStock = useQuery({ queryKey: ['pos-stock', branchId], queryFn: () => api.stock(branchId), enabled: posOpen && Boolean(branchId), staleTime: 0 })
  const availableProducts = (products.data || []).filter(product => product.status === 'ACTIVE' && (branchStock.data || []).some(stock => stock.productId === product.id && Number(stock.quantity) > 0))
  const remaining = id => Math.max(0, Math.round((Number(branchStock.data?.find(stock => stock.productId === id)?.quantity || 0) - Number(cart.find(item => item.productId === id)?.quantity || 0)) * 1000) / 1000)
  const changeBranch = id => { setCustomer(null); checkoutAttempt.current = null; setBranchId(id); setProductId(''); setCart([]); setQuantity('1'); setCheckoutError('') }
  const data = summary.data || {}; const rows = Array.isArray(orders.data) ? orders.data : (orders.data?.content || [])
  const selectedProduct = products.data?.find((item) => item.id === productId); const total = useMemo(() => cart.reduce((sum, item) => sum + Number(item.unitPrice) * Number(item.quantity), 0), [cart])
  const addToCart = () => { if (!branchId || !branchStock.isSuccess || branchStock.isFetching || !availableProducts.some(item => item.id === productId)) return setCheckoutError('Select an available product from this branch.'); if (!Number.isFinite(Number(quantity)) || Number(quantity) <= 0 || Number(quantity) > remaining(productId)) return setCheckoutError('The quantity exceeds available stock for this branch.'); setCheckoutError(''); setCart((items) => { const existing = items.find((item) => item.productId === productId); if (existing) return items.map((item) => item.productId === productId ? { ...item, quantity: Math.round((Number(item.quantity) + Number(quantity)) * 1000) / 1000 } : item); return [...items, { productId, name: selectedProduct.name, unitPrice: selectedProduct.unitPrice, quantity: Number(quantity) }] }); setQuantity('1') }
  const checkout = async () => {
    if (!branchId || !cart.length) return setCheckoutError('Select a branch and add at least one product.')
    setCheckoutBusy(true); setCheckoutError('')
    const payload = { branchId, paymentMethod, customerId: customer?.id || null, items: cart.map(({ productId, quantity }) => ({ productId, quantity })) }
    const signature = JSON.stringify(payload)
    try {
      if (checkoutAttempt.current?.signature !== signature) {
        const latest = await branchStock.refetch()
        if (latest.isError) throw new Error('Could not verify branch stock. Please try again.')
        if (cart.some(item => Number(latest.data?.find(stock => stock.productId === item.productId)?.quantity || 0) < Number(item.quantity))) throw new Error('Stock has changed. Review the available quantities before completing the sale.')
        checkoutAttempt.current = { signature, key: crypto.randomUUID() }
      }
      await api.checkout({ ...payload, idempotencyKey: checkoutAttempt.current.key })
      checkoutAttempt.current = null; setCart([]); setCustomer(null); setPosOpen(false)
      for (const key of ['sales-summary','sales-orders','pos-stock','inventory','branch-stock','stock-movements','dashboard','customer-directory','customer-details','customer-summary','customer-history','contacts','report']) queryClient.invalidateQueries({ queryKey: [key] })
    } catch (error) { setCheckoutError(error.message) } finally { setCheckoutBusy(false) }
  }
  return <section className="sales-page"><div className="sales-heading"><div><p className="eyebrow">SALES &amp; ORDERS</p><h1>Sales &amp; Orders</h1><p>Manage transactions, customer orders, and payments from one place.</p></div><button className="sales-primary" onClick={() => setPosOpen(true)}><Plus size={15}/> New Sale</button></div>
    {(summary.isError || orders.isError) && <div className="sales-error">We couldn’t load sales data right now. Please check the backend connection and try again.</div>}
    <div className="sales-metrics"><div><small>Total Revenue</small><strong>{money(data.revenue)}</strong><em>Completed sales</em></div><div><small>Completed Sales</small><strong>{data.completedSales || 0}</strong><em>Successful transactions</em></div><div><small>Pending Orders</small><strong>{data.pendingOrders || 0}</strong><em>Awaiting action</em></div><div><small>Average Sale</small><strong>{money(data.averageSaleValue)}</strong><em>Per completed sale</em></div></div>
    <div className="sales-links"><a href="#recent-transactions">View all orders <ArrowRight size={14}/></a><button onClick={() => setPosOpen(true)}>Open POS <ArrowRight size={14}/></button></div>
    <div className="sales-toolbar"><label><Search size={15}/><input value={search} onChange={(e)=>setSearch(e.target.value)} placeholder="Search customer or order"/></label><select value={status} onChange={(e)=>setStatus(e.target.value)}><option value="">All statuses</option><option value="PENDING">Pending</option><option value="CONFIRMED">Confirmed</option><option value="COMPLETED">Completed</option><option value="CANCELLED">Cancelled</option></select></div>
    <div className="data-card"><div className="data-card-heading"><strong>Recent transactions</strong><span>{orders.isLoading ? 'Loading...' : `${rows.length} records`}</span></div><div className="table-responsive"><PaginatedTable className="table module-table"><thead><tr><th>Order</th><th>Customer</th><th>Status</th><th>Total</th><th>Date</th></tr></thead><tbody>{rows.map((order)=><tr key={order.id}><td>#{order.id.slice(0,8)}</td><td>{order.customerId && canManageCustomers(user.data?.role) ? <Link to={`/customers?customerId=${order.customerId}`}>{order.customerName || 'Customer'}</Link> : order.customerName || 'Walk-in customer'}</td><td><span className="sales-status">{order.status}</span></td><td>{money(order.totalAmount)}</td><td>{order.createdAt ? new Date(order.createdAt).toLocaleDateString() : '—'}</td></tr>)}</tbody></PaginatedTable>{!orders.isLoading && !rows.length && <div className="sales-empty"><strong>No sales yet</strong><span>Completed transactions will appear here once you make your first sale.</span><button onClick={() => setPosOpen(true)}>Create a sale <ArrowRight size={14}/></button></div>}</div></div>
    {posOpen && <div className="sales-pos"><div className="sales-pos-card"><div className="sales-pos-heading"><div><p className="eyebrow">POINT OF SALE</p><h2>New sale</h2></div><button disabled={checkoutBusy} onClick={() => setPosOpen(false)}>Close</button></div><div className="sales-pos-grid"><label>Branch<select disabled={checkoutBusy} value={branchId} onChange={(e) => changeBranch(e.target.value)}><option value="">Select branch</option>{(branches.data || []).map((branch) => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></label><label>Product<select disabled={!branchId || branchStock.isFetching || branchStock.isError || products.isError || checkoutBusy} value={productId} onChange={(e) => { setProductId(e.target.value); setQuantity('1'); setCheckoutError('') }}><option value="">{!branchId ? 'Select a branch first' : branchStock.isFetching ? 'Loading branch stock…' : 'Select available product'}</option>{availableProducts.map((product) => <option key={product.id} value={product.id}>{product.name} · {remaining(product.id)} available · {money(product.unitPrice)}</option>)}</select></label><label>Quantity<input type="number" min=".001" step=".001" max={remaining(productId)} disabled={!productId || checkoutBusy} value={quantity} onChange={(e) => setQuantity(e.target.value)} /></label><button className="sales-add" disabled={!branchId || !productId || !branchStock.isSuccess || branchStock.isFetching || checkoutBusy || Number(quantity) <= 0 || Number(quantity) > remaining(productId)} onClick={addToCart}>Add item</button></div>{canSelectSaleCustomer(user.data?.role) && <SaleCustomerPicker key={branchId} branchId={branchId} selected={customer} onChange={setCustomer} disabled={checkoutBusy}/>}{branchStock.isError && <p className="sales-error" role="alert">{branchStock.error.message}</p>}{products.isError && <p className="sales-error" role="alert">{products.error.message}</p>}{branchId && branchStock.isSuccess && !branchStock.isFetching && !availableProducts.length && <p>No active products with stock are available at this branch.</p>}<div className="sales-cart">{cart.map((item) => <div key={item.productId}><span>{item.name} × {item.quantity}</span><strong>{money(Number(item.unitPrice) * Number(item.quantity))}</strong></div>)}{!cart.length && <span>No items added yet.</span>}</div><div className="sales-pos-footer"><label>Payment<select disabled={checkoutBusy} value={paymentMethod} onChange={(e) => setPaymentMethod(e.target.value)}><option value="CASH">Cash</option><option value="MOBILE_MONEY">Mobile Money</option></select></label><strong>Total {money(total)}</strong><button className="sales-primary" disabled={checkoutBusy || !branchId || !cart.length || branchStock.isFetching || !branchStock.isSuccess} onClick={checkout}>{checkoutBusy ? 'Processing...' : 'Complete sale'}</button></div>{checkoutError && <div className="sales-error">{checkoutError}</div>}</div></div>}
  </section>
}
