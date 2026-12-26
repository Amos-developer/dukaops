import React from 'react'
import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import AppShell from '../../src/components/layout/AppShell'
import DashboardPage from '../../src/views/DashboardPage'
import InventoryPage from '../../src/views/InventoryPage'
import StockMovementsPage from '../../src/views/StockMovementsPage'
import { FeedbackProvider } from '../../src/components/ui/FeedbackProvider'
import { branches, categoryInventory, dashboard, inventory, user } from './fixtures'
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
import '../../src/styles/theme.css'
import '../../src/styles/feedback.css'

if (import.meta.env.DEV) {
  const client = new QueryClient({ defaultOptions: { queries: { enabled: false, staleTime: Infinity, retry: false } } })
  client.setQueryData(['session'], user)
  client.setQueryData(['dashboard'], dashboard)
  client.setQueryData(['inventory'], inventory)
  client.setQueryData(['stock-movements'], inventory)
  client.setQueryData(['category-branches', user.tenantId], branches)
  client.setQueryData(['category-inventory', '', 'quantity'], categoryInventory)
  const screen = new URLSearchParams(window.location.search).get('screen') || 'dashboard'
  const pages = { dashboard: DashboardPage, inventory: InventoryPage, movements: StockMovementsPage }
  const Page = pages[screen] || DashboardPage
  createRoot(document.getElementById('root')).render(
    <QueryClientProvider client={client}><MemoryRouter initialEntries={[`/${screen}`]}><FeedbackProvider><AppShell><Page /></AppShell></FeedbackProvider></MemoryRouter></QueryClientProvider>,
  )
}
