import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import ProfitTab from './ProfitTab'
import { BarChart3, Download, Package, ShoppingCart, TrendingUp, Users } from 'lucide-react'
import { api } from '../services/api'
import { businessAdmin } from '../services/permissions'
import { reportFilters } from '../services/reportParams'
import { useFeedback } from '../components/ui/FeedbackProvider'
import InventoryByCategory from '../components/dashboard/InventoryByCategory'
import PaginatedTable from '../components/ui/PaginatedTable'

const tabs = [['overview','Overview'],['sales','Sales'],['profit','Profit'],['inventory','Inventory'],['products','Products'],['customers','Customers'],['suppliers','Suppliers']]
const ranges = { today: 'Today', seven: 'Last 7 days', thirty: 'Last 30 days', month: 'This month' }
const money = value => `TZS ${Number(value || 0).toLocaleString()}`

export default function ReportsPage() {
  const feedback = useFeedback()
  const session = useQuery({ queryKey: ['session'], queryFn: api.currentUser })
  const branchList = useQuery({ queryKey: ['report-branches', session.data?.tenantId], queryFn: () => api.branches(session.data.tenantId), enabled: Boolean(session.data?.tenantId) })
  const [searchParams, setParams] = useSearchParams()
  const requestedTab = searchParams.get('tab') || 'overview'
  const tab = tabs.some(([key]) => key === requestedTab) && (!['customers','suppliers'].includes(requestedTab) || businessAdmin(session.data?.role)) ? requestedTab : 'overview'
  const setTab = next => setParams(next === 'overview' ? {} : { tab: next })
  const products = useQuery({ queryKey: ['report-products'], queryFn: api.products, enabled: tab !== 'profit' })
  const [range, setRange] = useState('thirty')
  const [branchId, setBranchId] = useState('')
  const [exporting, setExporting] = useState(false)
  const manager = session.data?.role === 'MANAGER'
  const contactReport = ['customers', 'suppliers'].includes(tab)
  const dateReport = ['overview', 'sales', 'products'].includes(tab)
  const selectedBranch = branchId || (manager ? branchList.data?.[0]?.id : '') || ''
  const filters = reportFilters(range, selectedBranch)
  const params = contactReport ? {} : dateReport ? filters : selectedBranch ? { branchId: selectedBranch } : {}
  const report = useQuery({ queryKey: ['report', tab, params], queryFn: () => api.report(tab, params), enabled: tab !== 'profit' && Boolean(session.data && (!manager || selectedBranch)) })
  const data = report.data || {}
  const productName = id => products.data?.find(item => item.id === id)?.name || id
  const branchName = id => branchList.data?.find(item => item.id === id)?.name || id
  const exportReport = async () => {
    setExporting(true)
    try {
      const csv = await api.exportReport('sales', selectedBranch, filters)
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
      const link = document.createElement('a')
      link.href = url; link.download = `dukaops-sales-${range}.csv`; link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      feedback.success('Sales report downloaded.')
    } catch (error) { feedback.error(error.message) } finally { setExporting(false) }
  }
  const missingAssignment = manager && branchList.isSuccess && !branchList.data?.length
  return <section className="reports-page">
    <div className="reports-head"><div><p className="eyebrow">BUSINESS INTELLIGENCE</p><h1>Reports &amp; Analytics</h1><p>{manager ? 'Stock and sales insights for your assigned branches.' : 'A clear view of business performance across your branches.'}</p></div><div className="reports-controls">
      {dateReport && <select aria-label="Report period" value={range} onChange={event => setRange(event.target.value)}>{Object.entries(ranges).map(([key,label]) => <option key={key} value={key}>{label}</option>)}</select>}
      {tab !== 'profit' && !contactReport && <select aria-label="Report branch" value={selectedBranch} onChange={event => setBranchId(event.target.value)} disabled={branchList.isPending || missingAssignment}>{!manager && <option value="">All branches</option>}{(branchList.data || []).map(branch => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select>}
      {['overview','sales'].includes(tab) && <button onClick={exportReport} disabled={exporting || report.isPending || report.isError || missingAssignment}><Download size={14}/>{exporting ? 'Exporting…' : 'Export sales'}</button>}
    </div></div>
    <div className="reports-tabs">{tabs.filter(([key]) => !['customers','suppliers'].includes(key) || businessAdmin(session.data?.role)).map(([key,label]) => <button key={key} className={tab === key ? 'active' : ''} aria-pressed={tab === key} onClick={() => setTab(key)}>{label}</button>)}</div>
    {branchList.isError ? <div className="reports-state" role="alert">{branchList.error.message}<button onClick={() => branchList.refetch()}>Try again</button></div> : missingAssignment ? <div className="role-scope-note">Ask your owner or administrator to assign a branch before viewing reports.</div> : tab === 'profit' ? <ProfitTab account={session.data} branchList={branchList}/> : report.isPending ? <div className="reports-state" role="status">Loading report…</div> : report.isError ? <div className="reports-state" role="alert">{report.error.message}<button onClick={() => report.refetch()}>Try again</button></div> : <>
      {['overview','sales'].includes(tab) ? <OverviewReport data={data} sales={tab === 'sales'}/> : tab === 'inventory' ? <InventoryReport data={data} branchName={branchName} productName={productName}/> : tab === 'products' ? <Panel title="Top-selling products"><ReportTable rows={(data.bestSelling || []).map(row => [productName(row[0]),row[1],money(row[2])])} headers={['Product','Quantity sold','Revenue']}/></Panel> : <div className="reports-kpis"><Kpi icon={Users} label={`Total ${tab}`} value={data.total || 0} detail="Current business total"/><Kpi icon={Users} label="Active" value={data.active || 0} detail="Current business total"/></div>}
      {['overview','inventory','products'].includes(tab) && <div className="report-panel"><p>Current inventory snapshot · category totals reflect the selected branch.</p><InventoryByCategory branchId={selectedBranch}/></div>}
    </>}
  </section>
}
function OverviewReport({ data, sales }) {
  const summary = data.summary || data
  return <><div className="reports-kpis"><Kpi icon={TrendingUp} label="Revenue" value={money(summary.revenue)}/><Kpi icon={ShoppingCart} label="Completed sales" value={summary.completedSales || 0}/><Kpi icon={Package} label="Total orders" value={summary.totalOrders || 0}/><Kpi icon={BarChart3} label="Average sale" value={money(summary.averageSaleValue)}/></div>{sales ? <div className="reports-grid"><Panel title="Sales trend"><MiniChart values={(data.byDay || []).map(row => Number(row[1] || 0))}/></Panel><Panel title="Payment methods"><ReportTable rows={(data.byPaymentMethod || []).map(row => [row[0],money(row[1]),row[2]])} headers={['Method','Amount','Payments']}/></Panel></div> : <div className="role-scope-note">{summary.lowStockProducts || 0} stock records need attention.<Link to="/inventory">Review inventory →</Link></div>}</>
}
function InventoryReport({ data, branchName, productName }) {
  const stock = data.stock || []
  return <><div className="reports-kpis"><Kpi icon={Package} label="Stock records" value={stock.length} detail="Current snapshot"/><Kpi icon={TrendingUp} label="Recorded movements" value={data.movements?.length || 0} detail="Latest available records"/><Kpi icon={Package} label="Low stock" value={stock.filter(row => Number(row[2]) > 0 && Number(row[2]) <= Number(row[3])).length} detail="Current snapshot"/><Kpi icon={Package} label="Out of stock" value={stock.filter(row => Number(row[2]) === 0).length} detail="Current snapshot"/></div><Panel title="Stock overview"><ReportTable rows={stock.map(row => [branchName(row[0]),productName(row[1]),row[2],row[3]])} headers={['Branch','Product','Current stock','Reorder level']}/></Panel></>
}
function Kpi({ icon: Icon, label, value, detail = 'Selected period' }) { return <div className="report-kpi"><span className="green"><Icon size={18}/></span><div><small>{label}</small><strong>{value}</strong><em>{detail}</em></div></div> }
function Panel({ title, children }) { return <div className="report-panel"><h2>{title}</h2>{children}</div> }
function ReportTable({ rows, headers }) { return rows.length ? <div className="table-responsive"><PaginatedTable className="report-table"><thead><tr>{headers.map(header => <th key={header}>{header}</th>)}</tr></thead><tbody>{rows.map((row,index) => <tr key={index}>{row.map((cell,column) => <td key={column}>{typeof cell === 'number' ? cell.toLocaleString() : String(cell ?? '—')}</td>)}</tr>)}</tbody></PaginatedTable></div> : <div className="empty-report">No records match this selection.</div> }
function MiniChart({ values }) { const max = Math.max(...values,1); if (!values.length) return <div className="empty-report">No sales recorded for this period.</div>; const points = values.map((value,index) => `${index/(values.length-1||1)*100},${100-value/max*82}`).join(' '); return <svg className="trend-chart" viewBox="0 0 100 100" preserveAspectRatio="none" role="img" aria-label="Sales revenue for the selected period"><polygon points={`0,100 ${points} 100,100`} fill="rgba(0,166,156,.1)"/><polyline points={points} fill="none" stroke="#00a69c" strokeWidth="2" vectorEffect="non-scaling-stroke"/></svg> }
