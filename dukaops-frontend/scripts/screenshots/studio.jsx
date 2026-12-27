import React from 'react'
import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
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
import { FeedbackProvider } from '../../src/components/ui/FeedbackProvider'
import { businessAdmin, canVisit, homePath, roleLabel } from '../../src/services/permissions'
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

if (import.meta.env.DEV) {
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
  client.setQueryData(['customer-summary'], { totalCustomers: 12, activeCustomers: 10 })
  const summary = { revenue: 1485000, completedSales: 24, totalOrders: 27, pendingOrders: 3, averageSaleValue: 61875, lowStockProducts: 2 }
  client.setQueryData(['sales-summary'], summary)
  client.setQueryData(['sales-orders','',''], { content: [] })
  client.setQueryData(['sales-user'], account)
  client.setQueryData(['sales-branches',user.tenantId], visibleBranches)
  client.setQueryData(['sales-products'], products)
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
  const members = ['OWNER','ADMIN','MANAGER','STAFF'].map(value => ({ id:`preview-${value.toLowerCase()}`,fullName:`Demo ${roleLabel(value)}`,email:`${value.toLowerCase()}@example.com`,role:value,status:'ACTIVE',createdAt:new Date().toISOString(),assignedBranches:businessAdmin(value)?[]:branches.slice(0,1) }))
  client.setQueryData(['team'], { user: account, branches, users: members })
  const requestedScreen = params.get('screen') || 'dashboard'
  const screen = canVisit(role,`/${requestedScreen}`) ? requestedScreen : homePath(role).slice(1)
  const pages = { dashboard:DashboardPage,inventory:InventoryPage,movements:StockMovementsPage,products:ProductsPage,branches:BranchesPage,team:TeamPage,settings:SettingsPage,reports:ReportsPage,sales:SalesPage }
  const Page = pages[screen] || InventoryPage
  const section = params.get('section')
  createRoot(document.getElementById('root')).render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[`/${screen}${section ? `?section=${section}` : ''}`]}><FeedbackProvider><AppShell><Page /></AppShell></FeedbackProvider></MemoryRouter></QueryClientProvider>)
}
