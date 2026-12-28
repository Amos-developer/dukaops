import React from 'react'
import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider, onlineManager } from '@tanstack/react-query'
import AppShell from '../../src/components/layout/AppShell'
import DashboardPage from '../../src/views/DashboardPage'
import InventoryPage from '../../src/views/InventoryPage'
import StockMovementsPage from '../../src/views/StockMovementsPage'
import ProductsPage from '../../src/views/ProductsPage'
import BranchesPage from '../../src/views/BranchesPage'
import TeamPage from '../../src/views/TeamPage'
import SettingsPage from '../../src/views/SettingsPage'
import ReportsPage from '../../src/views/ReportsPage'
import SalesPage from '../../src/views/SalesPage'
import ContactsPage from '../../src/views/ContactsPage'
import { FeedbackProvider } from '../../src/components/ui/FeedbackProvider'
import { businessAdmin, canVisit, canUseTransfers, homePath, roleLabel } from '../../src/services/permissions'
import { reportFilters } from '../../src/services/reportParams'
import { branches, categoryInventory, dashboard, inventory, products, user } from './fixtures'
import 'bootstrap/dist/css/bootstrap.min.css'
import '../../src/styles/index.css'
import '../../src/styles/layout.css'
import '../../src/styles/dashboard.css'
import '../../src/styles/section-page.css'
import '../../src/styles/modules.css'
import '../../src/styles/status.css'
import '../../src/styles/product-page.css'
import '../../src/styles/inventory-page.css'
import '../../src/styles/inventory-overrides.css'
import '../../src/styles/movement-page.css'
import '../../src/styles/page-heading-overrides.css'
import '../../src/styles/crud.css'
import '../../src/styles/branch-page.css'
import '../../src/styles/team-page.css'
import '../../src/styles/sales-page.css'
import '../../src/styles/reports-page.css'
import '../../src/styles/theme.css'
import '../../src/styles/feedback.css'
import '../../src/styles/contacts-page.css'

if (import.meta.env.DEV) {
  // Preview only: use seeded records even when a page explicitly enables a query.
  onlineManager.setOnline(false)
  const params = new URLSearchParams(window.location.search)
  const requestedRole = params.get('role')?.toUpperCase() || 'OWNER'
  const role = ['OWNER','ADMIN','MANAGER','STAFF'].includes(requestedRole) ? requestedRole : 'OWNER'
  const account = { ...user, userId: `preview-${role.toLowerCase()}`, role }
  const visibleBranches = businessAdmin(role) ? branches : branches.slice(0,1)
  const stock = inventory.stock.filter(item => visibleBranches.some(branch => branch.id === item.branchId))
  const movements = role === 'STAFF' ? [] : inventory.movements.filter(item => visibleBranches.some(branch => branch.id === item.branchId))
  const pageData = { ...inventory, branches: visibleBranches, stock, movements }
  const client = new QueryClient({ defaultOptions: { queries: { enabled: false, staleTime: Infinity, retry: false } } })
  client.setQueryData(['session'], account)
  client.setQueryData(['settings','business'], { tenantId: user.tenantId, businessName: 'DukaOps Demo', businessEmail: 'hello@example.com', currency: 'TZS', timezone: 'Africa/Dar_es_Salaam', dateFormat: 'dd/MM/yyyy' })
  client.setQueryData(['settings','profile'], { fullName: `Demo ${roleLabel(role)}`, email: 'demo@example.com', role, status: 'ACTIVE' })
  client.setQueryData(['settings','preferences'], { currency: 'TZS', timezone: 'Africa/Dar_es_Salaam', dateFormat: 'dd/MM/yyyy' })
  client.setQueryData(['settings','notifications'], { lowStockAlerts: true, inAppNotifications: true, emailNotifications: false })
  client.setQueryData(['settings','subscription'], { available: false, message: 'Subscription information is not enabled yet.' })
  client.setQueryData(['workspace-branches',user.tenantId], visibleBranches)
  client.setQueryData(['settings-branches',user.tenantId], visibleBranches)
  client.setQueryData(['dashboard'], { ...dashboard, ...pageData, user: account, stockByBranch: visibleBranches.map(branch => ({ ...branch, stock: stock.filter(item => item.branchId === branch.id) })) })
  client.setQueryData(['inventory'], pageData)
  client.setQueryData(['stock-movements'], pageData)
  client.setQueryData(['branches'], { branches: visibleBranches })
  client.setQueryData(['products'], { products })
  client.setQueryData(['categories'], ['Groceries','Beverages','Household'].map(name => ({ id: name.toLowerCase(), name, active: true })))
  client.setQueryData(['customer-summary'], { totalCustomers: 1, activeCustomers: 1, totalSpent: 250000 })
  const summary = { revenue: 1485000, completedSales: 24, totalOrders: 27, pendingOrders: 3, averageSaleValue: 61875, lowStockProducts: 2 }
  client.setQueryData(['sales-summary'], summary)
  client.setQueryData(['sales-orders','',''], { content: [] })
  client.setQueryData(['sales-user'], account)
  client.setQueryData(['sales-branches',user.tenantId], visibleBranches)
  client.setQueryData(['sales-products'], products)
  for (const branch of visibleBranches) client.setQueryData(['pos-stock',branch.id], stock.filter(item=>item.branchId===branch.id))
  client.setQueryData(['category-branches',user.tenantId], visibleBranches)
  const categoryTotals = records => ({ totalQuantity: records.reduce((sum,item) => sum + item.quantity,0), categories: categoryInventory.categories.map(category => ({ ...category, quantity: records.filter(item => products.find(product => product.id === item.productId)?.categoryId === category.categoryId).reduce((sum,item) => sum + item.quantity,0) })) })
  client.setQueryData(['category-inventory','','quantity'], categoryTotals(stock))
  for (const branch of visibleBranches) client.setQueryData(['category-inventory',branch.id,'quantity'], categoryTotals(stock.filter(item => item.branchId === branch.id)))
  const selectedBranch = role === 'MANAGER' ? visibleBranches[0]?.id || '' : ''
  const filters = reportFilters('thirty',selectedBranch)
  client.setQueryData(['report-branches',user.tenantId], visibleBranches)
  client.setQueryData(['report-products'], products)
  client.setQueryData(['report','overview',filters], summary)
  client.setQueryData(['report','sales',filters], { summary, byDay: [['Day 1',10000],['Day 2',25000]], byPaymentMethod: [['CASH',25000,3]] })
  const profitFilters = {branchId:selectedBranch,from:'2026-12-01',to:'2026-12-30'}
  const incomplete = params.get('incomplete') === '1'
  const profitBranch = (branch,index) => ({branchId:branch.id,branchName:branch.name,sales:index?120000:1485000,completedSales:index?4:24,knownCostOfGoods:index?70000:930000,costOfGoods:incomplete&&!index?null:index?70000:930000,expenses:index?80000:185000,profit:incomplete&&!index?null:index?-30000:370000,profitMargin:incomplete&&!index?null:index?-25:24.92,complete:!(incomplete&&!index),uncostedSales:incomplete&&!index?1:0,missingCostLines:incomplete&&!index?1:0,ordersWithoutItems:0})
  const profitRows = visibleBranches.map(profitBranch)
  const profitSummary = profitRows.reduce((result,row)=>{for(const key of ['sales','completedSales','knownCostOfGoods','expenses','uncostedSales','missingCostLines','ordersWithoutItems'])result[key]=(result[key]||0)+row[key];return result},{})
  Object.assign(profitSummary,{complete:!incomplete,costOfGoods:incomplete?null:profitSummary.knownCostOfGoods,profit:incomplete?null:profitSummary.sales-profitSummary.knownCostOfGoods-profitSummary.expenses,profitMargin:incomplete?null:Number(((profitSummary.sales-profitSummary.knownCostOfGoods-profitSummary.expenses)*100/profitSummary.sales).toFixed(2))})
  client.setQueryData(['profit-configuration'],{currency:'TZS',timezone:'Africa/Dar_es_Salaam',from:profitFilters.from,to:profitFilters.to,canManage:businessAdmin(role)})
  client.setQueryData(['profit-report',profitFilters],{summary:profitSummary,branches:profitRows,currency:'TZS',timezone:'Africa/Dar_es_Salaam',from:profitFilters.from,to:profitFilters.to})
  const demoExpense = {id:'b8da584d-2e32-4498-a27a-5fe4ece64a20',branchId:visibleBranches[0]?.id,branchName:visibleBranches[0]?.name,incurredOn:'2026-12-20',category:'RENT',description:'December shop rent',reference:'RENT-DEC-01',amount:150000,status:'RECORDED',recordedBy:'Demo Owner'}
  for(const voided of [false,true])client.setQueryData(['profit-expenses',profitFilters,0,voided],{content:[demoExpense],totalElements:1,totalPages:1,page:0})
  client.setQueryData(['profit-missing-costs',profitFilters,0],{content:incomplete?[{itemId:'558ca73a-831b-444b-bd75-a1d5b203c577',orderId:'18012b72-7b43-457b-b372-d9a1d62bd6cf',branchName:visibleBranches[0]?.name,createdAt:'2026-12-20T08:00:00Z',productName:products[0].name,sku:products[0].sku,quantity:5}]:[],totalElements:incomplete?1:0,totalPages:incomplete?1:0,page:0})
  const members = ['OWNER','ADMIN','MANAGER','STAFF'].map(value => ({ id:`preview-${value.toLowerCase()}`,fullName:`Demo ${roleLabel(value)}`,email:`${value.toLowerCase()}@example.com`,role:value,status:'ACTIVE',createdAt:new Date().toISOString(),assignedBranches:businessAdmin(value)?[]:branches.slice(0,1) }))
  client.setQueryData(['team'], { user: account, branches, users: members })
  const purchase = { id:'b6d54a32-f805-428e-b11c-0014109e46a1', supplierId:'demo-supplier', supplierName:'Kariakoo Wholesale', branchId:visibleBranches[0]?.id, branchName:visibleBranches[0]?.name, reference:'INV-2026-042', notes:'Deliver to the receiving desk.', dueDate:'2027-01-10', status:'PARTIAL', total:180000, paid:60000, balance:120000, createdAt:'2026-12-27T08:00:00Z', items:products.slice(0,2).map(product=>({ productId:product.id,productName:product.name,sku:product.sku,quantity:20,received:8,unitCost:4500,lineTotal:90000 })), events:[{ kind:'PAYMENT',amount:60000,method:'CASH',reference:'DEP-01',performedBy:'Demo Owner',createdAt:'2026-12-27T08:10:00Z' },{ kind:'RECEIPT',performedBy:'Demo Manager',createdAt:'2026-12-27T09:00:00Z' }] }
  client.setQueryData(['purchases',{branchId:'',status:'',search:'',page:0}],{content:[purchase],totalElements:1,totalPages:1,page:0,summary:{orderedValue:180000,outstanding:120000}})
  client.setQueryData(['purchase',purchase.id],purchase)
  client.setQueryData(['purchase-suppliers'],{content:[{id:'demo-supplier',businessName:'Kariakoo Wholesale',status:'ACTIVE'}]})
  client.setQueryData(['purchase-products'],products)
  const transferStatus = ['REQUESTED','APPROVED','IN_TRANSIT','PARTIAL','RECEIVED','CANCELLED'].includes(params.get('transferStatus')) ? params.get('transferStatus') : 'PARTIAL'
  const incoming = params.get('direction') === 'incoming'
  const sourceBranch = branches[incoming ? 1 : 0], destinationBranch = branches[incoming ? 0 : 1]
  const transfer = { id:'e451685c-5a0d-4e27-ade7-8287d085409a', sourceBranchId:sourceBranch.id,destinationBranchId:destinationBranch.id,sourceBranchName:sourceBranch.name,destinationBranchName:destinationBranch.name,createdBy:account.userId,reference:'RESTOCK-042',notes:'Deliver to the branch receiving desk.',status:transferStatus,createdAt:'2026-12-27T08:00:00Z',updatedAt:'2026-12-27T11:00:00Z',items:products.slice(0,2).map(product=>({productId:product.id,productName:product.name,sku:product.sku,quantity:20,received:transferStatus==='RECEIVED'?20:transferStatus==='PARTIAL'?8:0})),events:[{kind:'REQUESTED',performedBy:'Demo Manager',lineCount:2,createdAt:'2026-12-27T08:00:00Z'},{kind:'APPROVED',performedBy:'Demo Owner',lineCount:0,createdAt:'2026-12-27T09:00:00Z'},{kind:'DISPATCHED',performedBy:'Demo Manager',lineCount:2,createdAt:'2026-12-27T10:00:00Z'},{kind:'RECEIVED',performedBy:'Demo Manager',lineCount:2,notes:'First delivery received. Remaining boxes are still on the way.',createdAt:'2026-12-27T11:00:00Z'}].slice(0,transferStatus==='REQUESTED'?1:transferStatus==='APPROVED'?2:transferStatus==='IN_TRANSIT'?3:4),permissions:{canApprove:businessAdmin(role)&&transferStatus==='REQUESTED',canDispatch:(businessAdmin(role)||!incoming)&&transferStatus==='APPROVED',canReceive:(businessAdmin(role)||incoming)&&['IN_TRANSIT','PARTIAL'].includes(transferStatus),canCancel:['REQUESTED','APPROVED'].includes(transferStatus)&&(businessAdmin(role)||(!incoming&&transferStatus==='REQUESTED'))} }
  client.setQueryData(['transfers',{branchId:'',status:'',search:'',page:0}],{content:[transfer],totalElements:1,totalPages:1,page:0,summary:{awaitingApproval:transferStatus==='REQUESTED'?1:0,inTransit:['IN_TRANSIT','PARTIAL'].includes(transferStatus)?1:0,completed:transferStatus==='RECEIVED'?1:0}})
  client.setQueryData(['transfer',transfer.id],transfer)
  client.setQueryData(['transfer-options',''],{sourceBranches:visibleBranches,destinationBranches:branches,products:[]})
  for(const branch of visibleBranches) client.setQueryData(['transfer-options',branch.id],{sourceBranches:visibleBranches,destinationBranches:branches,products:products.slice(0,2).map(product=>({productId:product.id,productName:product.name,sku:product.sku,available:30}))})
  const requestedScreen = params.get('screen') || 'dashboard'
  const demoCustomer = { id:'c213098f-45bc-4da2-a22c-860513528992',name:'Asha Mashauri',phone:'+255712345678',email:'asha@example.com',address:'Dar es Salaam',notes:'Prefers collection from the main branch.',status:'ACTIVE',createdAt:'2026-06-01T08:00:00Z',updatedAt:'2026-12-27T11:00:00Z',totalOrders:3,completedOrders:2,totalSpent:250000,lastPurchaseAt:'2026-12-27T11:00:00Z' }
  const demoHistory = [
    {id:'ef0cb950-a5c3-47ab-b788-5f56f1830652',branchId:branches[0].id,branchName:branches[0].name,customerId:demoCustomer.id,customerName:demoCustomer.name,customerPhone:demoCustomer.phone,status:'COMPLETED',totalAmount:185000,createdAt:'2026-12-27T11:00:00Z',items:[{productId:products[0].id,productName:products[0].name,sku:products[0].sku,quantity:10,unitPrice:18500,lineTotal:185000}]},
    {id:'bb6faf5e-28dc-439a-ab1d-eeb8a940f475',branchId:branches[1].id,branchName:branches[1].name,customerId:demoCustomer.id,customerName:demoCustomer.name,customerPhone:demoCustomer.phone,status:'COMPLETED',totalAmount:65000,createdAt:'2026-12-26T09:00:00Z',items:[{productId:products[1].id,productName:products[1].name,sku:products[1].sku,quantity:10,unitPrice:6500,lineTotal:65000}]},
    {id:'7d41dc60-d1b1-43f9-b731-5db18d8ccb7f',branchId:branches[0].id,branchName:branches[0].name,customerId:demoCustomer.id,customerName:demoCustomer.name,customerPhone:demoCustomer.phone,status:'PENDING',totalAmount:18500,createdAt:'2026-12-28T09:00:00Z',items:[{productId:products[0].id,productName:products[0].name,sku:products[0].sku,quantity:1,unitPrice:18500,lineTotal:18500}]},
  ]
  const demoUnlinked = {id:'7ef117e0-dd4c-4a77-b999-fd5e8a3e684b',branchId:branches[0].id,branchName:branches[0].name,customerId:null,customerName:'Recorded customer',customerPhone:'+255712121212',status:'COMPLETED',totalAmount:74000,createdAt:'2026-12-25T09:00:00Z'}
  client.setQueryData(['customer-directory',{search:'',status:'',sort:'newest',page:0}],{content:[demoCustomer],totalElements:1,totalPages:1})
  client.setQueryData(['customer-details',demoCustomer.id],demoCustomer)
  client.setQueryData(['customer-history',demoCustomer.id,'',0],{content:demoHistory,totalElements:3,totalPages:1})
  client.setQueryData(['customer-history',demoCustomer.id,'COMPLETED',0],{content:demoHistory.filter(item=>item.status==='COMPLETED'),totalElements:2,totalPages:1})
  client.setQueryData(['customer-unlinked-sales','',0],{content:[demoUnlinked],totalElements:1,totalPages:1})
  for(const item of demoHistory)client.setQueryData(['customer-sale',item.id],item)
  for(const branch of visibleBranches)for(const search of ['As','Ash','Asha'])client.setQueryData(['pos-customer-search',branch.id,search,0],{content:[{id:demoCustomer.id,name:demoCustomer.name,phone:demoCustomer.phone}],totalElements:1,totalPages:1})
  const screen = requestedScreen==='transfers' ? (canUseTransfers(role)?'transfers':'inventory') : canVisit(role,requestedScreen==='profit'?'/reports':requestedScreen==='purchases'?'/customers':`/${requestedScreen}`) ? requestedScreen : homePath(role).slice(1)
  const pages = { dashboard:DashboardPage,inventory:InventoryPage,transfers:InventoryPage,movements:StockMovementsPage,products:ProductsPage,branches:BranchesPage,team:TeamPage,settings:SettingsPage,reports:ReportsPage,profit:ReportsPage,sales:SalesPage,purchases:ContactsPage,customers:ContactsPage }
  const Page = pages[screen] || InventoryPage
  const section = params.get('section')
  createRoot(document.getElementById('root')).render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[screen==='profit'?'/reports?tab=profit':screen==='customers'&&params.get('detail')==='1'?`/customers?customerId=${demoCustomer.id}`:screen==='transfers'?'/inventory?tab=transfers':screen==='purchases'?'/customers?type=suppliers&tab=purchases':`/${screen}${section ? `?section=${section}` : ''}`]}><FeedbackProvider><AppShell><Page /></AppShell></FeedbackProvider></MemoryRouter></QueryClientProvider>)
}
