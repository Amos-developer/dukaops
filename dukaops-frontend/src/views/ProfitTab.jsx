import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { AlertTriangle, Plus, SearchCheck, Wallet } from 'lucide-react'
import { api } from '../services/api'
import { canManageProfit, canViewProfit } from '../services/permissions'
import CrudModal from '../components/ui/CrudModal'
import StatusBadge from '../components/ui/StatusBadge'
import { useFeedback } from '../components/ui/FeedbackProvider'
import '../styles/profit.css'

const categories = { RENT:'Rent',SALARIES:'Salaries',TRANSPORT:'Transport',UTILITIES:'Utilities',OTHER:'Other' }
const date = value => value ? new Date(`${value.slice(0,10)}T00:00:00`).toLocaleDateString(undefined,{year:'numeric',month:'short',day:'numeric'}) : '—'
export default function ProfitTab({ account, branchList }) {
  const allowed=canViewProfit(account?.role), admin=canManageProfit(account?.role)
  const client=useQueryClient(), feedback=useFeedback()
  const [branch,setBranch]=useState(''),[from,setFrom]=useState(''),[to,setTo]=useState(''),[section,setSection]=useState('expenses')
  const [expensePage,setExpensePage]=useState(0),[costPage,setCostPage]=useState(0),[includeVoided,setIncludeVoided]=useState(false)
  const [modal,setModal]=useState(null),[form,setForm]=useState({}),[selected,setSelected]=useState(null),[key,setKey]=useState(''),[busy,setBusy]=useState(false),[error,setError]=useState('')
  const config=useQuery({queryKey:['profit-configuration'],queryFn:api.profitConfiguration,enabled:allowed})
  const branches=branchList.data || [], selectedBranch=branch || (account?.role==='MANAGER'?branches[0]?.id || '':'')
  const filters={branchId:selectedBranch,from:from || config.data?.from || '',to:to || config.data?.to || ''}
  const enabled=allowed && Boolean(filters.from && filters.to && (account?.role!=='MANAGER' || selectedBranch))
  const report=useQuery({queryKey:['profit-report',filters],queryFn:()=>api.profit(filters),enabled})
  const expenses=useQuery({queryKey:['profit-expenses',filters,expensePage,includeVoided],queryFn:()=>api.profitExpenses({...filters,page:expensePage,includeVoided}),enabled:enabled && section==='expenses'})
  const missing=useQuery({queryKey:['profit-missing-costs',filters,costPage],queryFn:()=>api.missingSaleCosts({...filters,page:costPage}),enabled:enabled && section==='costs'})
  const currency=report.data?.currency || config.data?.currency || 'TZS'
  const money=value=>value==null?'Incomplete':`${currency} ${Number(value).toLocaleString(undefined,{minimumFractionDigits:2,maximumFractionDigits:2})}`
  const summary=report.data?.summary, activeBranches=branches.filter(item=>item.status==='ACTIVE')
  const resetPages=()=>{setExpensePage(0);setCostPage(0)}
  const refresh=()=>Promise.all(['profit-report','profit-expenses','profit-missing-costs'].map(queryKey=>client.invalidateQueries({queryKey:[queryKey]})))
  const open=(action,item)=>{
    setError('');setSelected(item || null);setKey(crypto.randomUUID());setModal(action)
    if(action==='expense')setForm({branchId:selectedBranch || activeBranches[0]?.id || '',incurredOn:filters.to>config.data.to?config.data.to:filters.to,category:'OTHER',description:'',reference:'',amount:''})
    else setForm({reason:'',unitCost:''})
  }
  const close=()=>{if(!busy){setModal(null);setError('')}}
  const submit=async event=>{
    event.preventDefault();setBusy(true);setError('')
    try {
      if(modal==='expense')await api.createExpense({...form,requestKey:key})
      if(modal==='void')await api.voidExpense(selected.id,form.reason)
      if(modal==='cost')await api.recordSaleCost(selected.itemId,{unitCost:form.unitCost,reason:form.reason})
      feedback.success(modal==='expense'?'Expense recorded.':modal==='void'?'Expense voided; profit totals updated.':'Historical cost recorded; profit totals updated.')
      setModal(null);setExpensePage(0);setCostPage(0);await refresh()
    } catch(failure){setError(failure.message)}finally{setBusy(false)}
  }
  if(!allowed)return null
  if(config.isPending)return <div className="profit-empty" role="status">Loading profit settings…</div>
  if(config.isError)return <Failure text="We couldn’t load profit settings." retry={()=>config.refetch()}/>
  return <div className="profit-workspace">
    <div className="profit-heading"><div><h2>Branch profit</h2><p>Completed sales − cost of goods − recorded operating expenses.</p></div>{admin && <button className="profit-primary" disabled={!activeBranches.length} onClick={()=>open('expense')}><Plus size={16}/> Record expense</button>}</div>
    {!admin && <div className="role-scope-note">Read-only profit and expense reports for your selected assigned branch. Owner or Admin manages expenses and missing costs.</div>}
    <div className="profit-filters"><Field label="From"><input type="date" value={filters.from} onChange={event=>{setFrom(event.target.value);resetPages()}}/></Field><Field label="To (inclusive)"><input type="date" value={filters.to} onChange={event=>{setTo(event.target.value);resetPages()}}/></Field><Field label="Branch"><select value={selectedBranch} onChange={event=>{setBranch(event.target.value);resetPages()}}>{admin && <option value="">All branches</option>}{branches.map(item=><option key={item.id} value={item.id}>{item.name}</option>)}</select></Field></div>
    <p className="profit-period-note">Calendar dates use {config.data.timezone}. Select up to 366 days.</p>
    {report.isPending && <div className="profit-empty" role="status">Loading profit report…</div>}
    {report.isError && <Failure text={report.error.message} retry={()=>report.refetch()}/>}
    {summary && !report.isError && <>
      <div className="profit-metrics"><Metric label="Sales" value={money(summary.sales)} hint={`${summary.completedSales} completed sales`}/><Metric label="Cost of goods" value={money(summary.costOfGoods)} hint={summary.complete?'Recorded sale costs':'Historical costs need review'}/><Metric label="Expenses" value={money(summary.expenses)} hint="Recorded expenses in this period"/><Metric label="Profit" value={summary.profit==null?'Unavailable':money(summary.profit)} hint={summary.profitMargin==null?'Sales − cost of goods − expenses':`${summary.profitMargin}% of sales`} loss={summary.profit!=null && Number(summary.profit)<0}/></div>
      {!summary.complete && <div className="profit-warning" role="status"><AlertTriangle size={20}/><div><strong>Profit is incomplete for {summary.uncostedSales} {Number(summary.uncostedSales)===1?'sale':'sales'}.</strong><p>Some sales are missing historical buying costs or item details. Recorded cost of goods so far: {money(summary.knownCostOfGoods)}. Missing costs are never treated as zero.</p><button onClick={()=>setSection('costs')}>Review missing costs</button></div></div>}
      <div className="profit-card"><div className="profit-panel-heading"><h3>Profit by branch</h3><span>{report.data.branches.length} {report.data.branches.length===1?'branch':'branches'}</span></div><div className="table-responsive"><table className="profit-table"><thead><tr><th>Branch</th><th>Sales</th><th>Cost of goods</th><th>Expenses</th><th>Profit</th><th>Margin</th></tr></thead><tbody>{report.data.branches.map(item=><tr key={item.branchId}><td><strong>{item.branchName}</strong><small>{item.completedSales} completed sales</small></td><td>{money(item.sales)}</td><td>{money(item.costOfGoods)}{!item.complete && <small>{item.uncostedSales} {Number(item.uncostedSales)===1?'sale needs':'sales need'} costs</small>}</td><td>{money(item.expenses)}</td><td className={item.profit!=null && Number(item.profit)<0?'profit-loss':'profit-value'}>{item.profit==null?'Unavailable':money(item.profit)}</td><td>{item.profitMargin==null?'—':`${item.profitMargin}%`}</td></tr>)}</tbody></table></div>{!report.data.branches.length && <div className="profit-empty">No branches to report.</div>}</div>
      <p className="profit-method">Costs are saved when a sale is created and stay fixed when catalogue costs change. Stock purchases and transfers are not operating expenses.</p>
    </>}
    <div className="profit-section-tabs" role="group" aria-label="Profit records"><button className={section==='expenses'?'active':''} aria-pressed={section==='expenses'} onClick={()=>setSection('expenses')}><Wallet size={15}/> Expenses</button><button className={section==='costs'?'active':''} aria-pressed={section==='costs'} onClick={()=>setSection('costs')}><SearchCheck size={15}/> Missing costs{summary?.uncostedSales>0?` (${Number(summary.missingCostLines)+Number(summary.ordersWithoutItems)})`:''}</button></div>
    {section==='expenses'?<>
      <div className="profit-expense-heading"><h3>Operating expenses</h3><label><input type="checkbox" checked={includeVoided} onChange={event=>{setIncludeVoided(event.target.checked);setExpensePage(0)}}/> Show voided records</label></div>
      {expenses.isPending && <div className="profit-empty" role="status">Loading expenses…</div>}
      {expenses.isError && <Failure text={expenses.error.message} retry={()=>expenses.refetch()}/>}
      {expenses.data && !expenses.isError && <div className="profit-card">{expenses.data.content.length?<div className="table-responsive"><table className="profit-table"><thead><tr><th>Date / branch</th><th>Expense</th><th>Amount</th><th>Status</th>{admin && <th>Action</th>}</tr></thead><tbody>{expenses.data.content.map(item=><tr key={item.id}><td>{date(item.incurredOn)}<small>{item.branchName}</small></td><td><strong>{item.description}</strong><small>{categories[item.category]}{item.reference?` · ${item.reference}`:''} · {item.recordedBy}</small>{item.voidReason && <small>Void reason: {item.voidReason}</small>}</td><td>{money(item.amount)}</td><td><StatusBadge tone={item.status==='VOIDED'?'warning':'success'}>{item.status==='VOIDED'?'Voided':'Recorded'}</StatusBadge></td>{admin && <td>{item.status==='RECORDED'?<button className="row-action" onClick={()=>open('void',item)} aria-label={`Void expense ${item.description}`}>Void</button>:'—'}</td>}</tr>)}</tbody></table></div>:<div className="profit-empty">No expenses match this branch and date range.</div>}<Pager page={expensePage} data={expenses.data} onPage={setExpensePage}/></div>}
    </>:<>
      <p className="profit-method">Only verified historical costs should be entered. Existing recorded costs cannot be overwritten. Sales without item details need a separate record review.</p>
      {missing.isPending && <div className="profit-empty" role="status">Loading missing costs…</div>}
      {missing.isError && <Failure text={missing.error.message} retry={()=>missing.refetch()}/>}
      {missing.data && !missing.isError && <div className="profit-card">{missing.data.content.length?<div className="table-responsive"><table className="profit-table"><thead><tr><th>Sale / date</th><th>Branch</th><th>Product</th><th>Quantity</th>{admin && <th>Action</th>}</tr></thead><tbody>{missing.data.content.map((item,index)=><tr key={item.itemId || `${item.orderId}-${index}`}><td>#{item.orderId.slice(0,8)}<small>{new Date(item.createdAt).toLocaleDateString(undefined,{year:'numeric',month:'short',day:'numeric',timeZone:config.data.timezone})}</small></td><td>{item.branchName}</td><td>{item.productName || 'Item details unavailable'}<small>{item.sku || 'A cost needs an item quantity'}</small></td><td>{item.quantity??'—'}</td>{admin && <td>{item.itemId?<button className="row-action" onClick={()=>open('cost',item)} aria-label={`Record cost for ${item.productName}`}>Record cost</button>:'Review sale records'}</td>}</tr>)}</tbody></table></div>:<div className="profit-empty">No missing sale costs in this period.</div>}<Pager page={costPage} data={missing.data} onPage={setCostPage}/></div>}
    </>}
    {modal && <div className="profit-modal"><CrudModal title={modal==='expense'?'Record operating expense':modal==='void'?'Void expense':'Record historical cost'} description={modal==='expense'?'Record an expense already incurred, such as rent or transport. Stock purchases belong under Suppliers.':modal==='void'?'Voiding excludes this expense from profit while keeping its history.':'Enter the verified buying cost at the time of this sale. This cost cannot be changed after recording.'} onClose={close} onSubmit={submit} busy={busy} error={error} submitLabel={modal==='expense'?'Save expense':modal==='void'?'Void expense':'Record verified cost'}><fieldset className="profit-fields" disabled={busy}>
      {modal==='expense'?<><div className="crud-form-grid"><Field label="Branch"><select required value={form.branchId} onChange={event=>setForm({...form,branchId:event.target.value})}><option value="">Choose branch</option>{activeBranches.map(item=><option key={item.id} value={item.id}>{item.name}</option>)}</select></Field><Field label="Expense date"><input required type="date" max={config.data.to} value={form.incurredOn} onChange={event=>setForm({...form,incurredOn:event.target.value})}/></Field><Field label="Category"><select value={form.category} onChange={event=>setForm({...form,category:event.target.value})}>{Object.entries(categories).map(([value,label])=><option key={value} value={value}>{label}</option>)}</select></Field><Field label={`Amount (${currency})`}><input required type="number" min="0.01" max="999999999999.99" step="0.01" value={form.amount} onChange={event=>setForm({...form,amount:event.target.value})}/></Field></div><Field label="Description"><input required maxLength={500} value={form.description} onChange={event=>setForm({...form,description:event.target.value})}/></Field><Field label="Receipt or reference (optional)"><input maxLength={100} value={form.reference} onChange={event=>setForm({...form,reference:event.target.value})}/></Field></>:modal==='void'?<><p>{selected.description} · <strong>{money(selected.amount)}</strong></p><Field label="Reason for voiding"><textarea required minLength={3} maxLength={500} value={form.reason} onChange={event=>setForm({...form,reason:event.target.value})}/></Field></>:<><p><strong>{selected.productName}</strong> · {selected.quantity} units · Sale #{selected.orderId.slice(0,8)}</p><Field label={`Historical unit cost (${currency})`}><input required type="number" min="0" max="9999999999.99" step="0.01" value={form.unitCost} onChange={event=>setForm({...form,unitCost:event.target.value})}/></Field><Field label="Verification source or reason"><textarea required minLength={5} maxLength={500} placeholder="For example: original supplier invoice reference." value={form.reason} onChange={event=>setForm({...form,reason:event.target.value})}/></Field></>}
    </fieldset></CrudModal></div>}
  </div>
}
function Metric({label,value,hint,loss}){return <div className={loss?'profit-metric loss':'profit-metric'}><span>{label}</span><strong>{value}</strong><small>{hint}</small></div>}
function Field({label,children}){return <label className="crud-field"><span>{label}</span>{children}</label>}
function Failure({text,retry}){return <div className="profit-error" role="alert">{text} <button type="button" onClick={retry}>Try again</button></div>}
function Pager({page,data,onPage}){return <div className="profit-pager"><span>{data.totalElements} records · Page {page+1} of {Math.max(1,data.totalPages)}</span><button type="button" disabled={!page} onClick={()=>onPage(page-1)}>Previous</button><button type="button" disabled={page+1>=data.totalPages} onClick={()=>onPage(page+1)}>Next</button></div>}
