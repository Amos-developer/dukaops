const viteEnv = import.meta.env || {}
const API_URL = viteEnv.VITE_API_URL || 'http://localhost:8000/api'
const credentialKey = 'dukaops.credentials'

export function getStoredCredentials() {
  try { return JSON.parse(sessionStorage.getItem(credentialKey) || localStorage.getItem(credentialKey) || 'null') } catch { return null }
}

export function saveCredentials(email, password, remember = Boolean(localStorage.getItem(credentialKey))) {
  clearCredentials()
  const storage = remember ? localStorage : sessionStorage
  storage.setItem(credentialKey, JSON.stringify({ email, password }))
}

export function clearCredentials() {
  localStorage.removeItem(credentialKey)
  sessionStorage.removeItem(credentialKey)
}

function authHeaders() {
  const stored = getStoredCredentials()
  const username = stored?.email || viteEnv.VITE_API_USERNAME
  const password = stored?.password || viteEnv.VITE_API_PASSWORD
  if (!username || !password) return {}
  return { Authorization: `Basic ${btoa(`${username}:${password}`)}` }
}

export async function registerBusiness(payload) {
  const response = await fetch(`${API_URL}/auth/register`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) })
  if (response.status === 409) throw new Error('That business or email is already registered. Try a different value.')
  if (response.status === 400) throw new Error('Please review the information and try again.')
  if (!response.ok) throw new Error('We could not create your workspace right now. Please try again shortly.')
  return response.json()
}

export async function authenticate(email, password) {
  let response
  try {
    response = await fetch(`${API_URL}/auth/me`, {
      headers: { Authorization: `Basic ${btoa(`${email}:${password}`)}` },
    })
  } catch {
    throw new Error('We could not connect to DukaOps right now. Please try again shortly.')
  }
  if (response.status === 401) throw new Error('We could not sign you in. Please check your email and password.')
  if (response.status === 403) throw new Error('You do not have permission to access this workspace.')
  if (!response.ok) throw new Error('Something went wrong while signing you in. Please try again.')
  return response.json()
}

export async function apiFetch(path) {
  let response
  try {
    response = await fetch(`${API_URL}${path}`, { headers: { ...authHeaders() } })
  } catch {
    throw new Error('We could not connect to DukaOps right now. Please try again shortly.')
  }
  if (response.status === 401) throw new Error('We could not sign you in. Please check your email and password.')
  if (response.status === 403) throw new Error('You do not have permission to complete this action.')
  if (response.status >= 500) throw new Error('DukaOps is temporarily unavailable. Please try again shortly.')
  if (path.startsWith('/reports/profit') && !response.ok) {
    const failure = await response.json().catch(() => null)
    throw new Error(failure?.message || 'Check the branch and date range, then try again.')
  }
  if ((response.status === 404 || response.status === 405) && path.startsWith('/team/invitations')) {
    throw new Error('Invitation listing is unavailable on the running server. Please restart the backend with the latest application version.')
  }
  if (!response.ok) throw new Error('Something went wrong while processing your request.')
  return response.headers.get('content-type')?.includes('text/csv') ? response.text() : response.json()
}

async function apiRequest(path, method, payload) {
  let response
  const publicRecovery = path === '/auth/forgot-password' || path === '/auth/reset-password'
  try {
    response = await fetch(`${API_URL}${path}`, { method, headers: { 'Content-Type': 'application/json', ...(publicRecovery ? {} : authHeaders()) }, body: payload === undefined ? undefined : JSON.stringify(payload) })
  } catch {
    throw new Error('We could not connect to DukaOps right now. Please try again shortly.')
  }
  if (response.status === 401) throw new Error('We could not sign you in. Please check your email and password.')
  if (response.status === 403) throw new Error('You do not have permission to complete this action.')
  if ((path.startsWith('/contacts/') || path.startsWith('/sales/')) && !response.ok) {
    const failure = await response.json().catch(() => null)
    throw new Error(failure?.message || 'We could not save these details. Review the information and try again.')
  }
  if (path.startsWith('/purchases') && !response.ok) {
    const failure = await response.json().catch(() => null)
    throw new Error(failure?.message || (response.status === 409 ? 'This order changed. Refresh it before trying again.' : 'We could not save this purchase. Check the details and try again.'))
  }
  if (path.startsWith('/transfers') && !response.ok) {
    const failure = await response.json().catch(() => null)
    throw new Error(failure?.message || 'We could not save this transfer. Refresh it and check the details before trying again.')
  }
  if (path.startsWith('/reports/profit') && !response.ok) {
    const failure = await response.json().catch(() => null)
    throw new Error(failure?.message || 'We could not save this profit record. Check the details and try again.')
  }
  if (response.status === 400) throw new Error('Please review the form details and try again.')
  if (path.startsWith('/messaging/')) {
    if (response.status === 503) throw new Error('SMS is not configured. Ask your system administrator to enable it.')
    if (response.status === 429) throw new Error('The hourly SMS limit has been reached. Please try again later.')
    if (response.status === 502) throw new Error('We could not refresh the delivery status. Please try again later.')
  }
  if (response.status === 409) throw new Error(method === 'DELETE' && path.startsWith('/products/') ? 'This product has stock or transaction records. Archive it instead.' : 'This record already exists. Please use different details.')
  if (path === '/auth/forgot-password' && response.status === 503) throw new Error('Password recovery is temporarily unavailable. Please try again later.')
  if (!response.ok) throw new Error('Something went wrong while saving your changes.')
  const responseBody = await response.text()
  return responseBody.trim() ? JSON.parse(responseBody) : null
}

async function apiFetchCollection(path) {
  const first = await apiFetch(path)
  const params = new URLSearchParams(path.split('?')[1] || '')
  if (!Array.isArray(first?.content) || Number(params.get('page') || 0) !== 0 || first.totalPages <= 1) return first
  const content = [...first.content]
  for (let page = 1; page < first.totalPages; page += 1) {
    params.set('page', String(page))
    const next = await apiFetch(`${path.split('?')[0]}?${params}`)
    if (!Array.isArray(next.content)) throw new Error('We could not load all records. Please try again.')
    content.push(...next.content)
  }
  return { ...first, content }
}

export const api = {
  profitConfiguration: () => apiFetch('/reports/profit/configuration'),
  profit: filters => apiFetch(`/reports/profit?${new URLSearchParams(Object.entries(filters).filter(([,value]) => value !== ''))}`),
  profitExpenses: filters => apiFetch(`/reports/profit/expenses?${new URLSearchParams(Object.entries(filters).filter(([,value]) => value !== ''))}`),
  missingSaleCosts: filters => apiFetch(`/reports/profit/missing-costs?${new URLSearchParams(Object.entries(filters).filter(([,value]) => value !== ''))}`),
  createExpense: payload => apiRequest('/reports/profit/expenses', 'POST', payload),
  voidExpense: (id, reason) => apiRequest(`/reports/profit/expenses/${id}/void`, 'POST', { reason }),
  recordSaleCost: (id, payload) => apiRequest(`/reports/profit/costs/${id}`, 'PUT', payload),
  customers: (filters = {}) => apiFetch(`/contacts/customers?${new URLSearchParams(Object.entries({ size: 10, ...filters }).filter(([, value]) => value !== ''))}`),
  customer: id => apiFetch(`/contacts/customers/${id}`),
  customerHistory: (id, { page = 0, status = '' } = {}) => apiFetch(`/contacts/customers/${id}/sales?${new URLSearchParams({ page, status })}`),
  saleCustomers: ({ branchId, search = '', page = 0 }) => apiFetch(`/sales/customers?${new URLSearchParams({ branchId, search, page })}`),
  unlinkedSales: ({ search = '', page = 0 } = {}) => apiFetch(`/sales/unlinked-orders?${new URLSearchParams({ search, page })}`),
  linkSaleCustomer: (id, customerId) => apiRequest(`/sales/orders/${id}/customer`, 'PUT', { customerId }),
  transfers: (filters = {}) => apiFetch(`/transfers?${new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== ''))}`),
  transfer: id => apiFetch(`/transfers/${id}`),
  transferOptions: (sourceBranchId = '') => apiFetch(`/transfers/options${sourceBranchId ? `?${new URLSearchParams({ sourceBranchId })}` : ''}`),
  createTransfer: payload => apiRequest('/transfers', 'POST', payload),
  approveTransfer: (id, payload) => apiRequest(`/transfers/${id}/approve`, 'POST', payload),
  dispatchTransfer: (id, payload) => apiRequest(`/transfers/${id}/dispatch`, 'POST', payload),
  receiveTransfer: (id, payload) => apiRequest(`/transfers/${id}/receipts`, 'POST', payload),
  cancelTransfer: (id, payload) => apiRequest(`/transfers/${id}/cancel`, 'POST', payload),
  purchases: (filters = {}) => apiFetch(`/purchases?${new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== ''))}`),
  purchase: id => apiFetch(`/purchases/${id}`),
  createPurchase: payload => apiRequest('/purchases', 'POST', payload),
  receivePurchase: (id, payload) => apiRequest(`/purchases/${id}/receipts`, 'POST', payload),
  payPurchase: (id, payload) => apiRequest(`/purchases/${id}/payments`, 'POST', payload),
  cancelPurchase: id => apiRequest(`/purchases/${id}/cancel`, 'POST'),
  customerSummary: () => apiFetch('/contacts/customers/summary'),
  categories: () => apiFetch('/categories'),
  createCategory: (payload) => apiRequest('/categories', 'POST', payload),
  updateCategory: (id, payload) => apiRequest(`/categories/${id}`, 'PUT', payload),
  categoryInventory: ({ branchId = '', view = 'quantity' } = {}) => {
    const params = new URLSearchParams({ view })
    if (branchId) params.set('branchId', branchId)
    return apiFetch(`/categories/inventory?${params}`)
  },
  smsConfiguration: () => apiFetch('/messaging/sms/configuration'),
  smsHistory: (page = 0) => apiFetch(`/messaging/sms?page=${page}`),
  sendCustomerSms: (payload) => apiRequest('/messaging/sms', 'POST', payload),
  refreshSms: (id) => apiRequest(`/messaging/sms/${id}/refresh`, 'POST'),
  requestPasswordReset: (email) => apiRequest('/auth/forgot-password', 'POST', { email }),
  resetPassword: (token, password) => apiRequest('/auth/reset-password', 'POST', { token, password }),
  settings: (section) => apiFetch(`/settings/${section}`),
  saveSettings: (section, payload) => apiRequest(`/settings/${section}`, 'PUT', payload),
  currentUser: () => apiFetch('/auth/me'),
  createTeamUser: (payload) => apiRequest('/team/users', 'POST', payload),
  deleteProduct: (id) => apiRequest(`/products/${id}`, 'DELETE'),
  branchDetails: (tenantId, branchId) => apiFetch(`/tenants/${tenantId}/branches/${branchId}`),
  updateReorderLevel: (branchId, productId, reorderLevel) => apiRequest(`/inventory/branches/${branchId}/stock/${productId}/reorder-level`, 'PATCH', { reorderLevel }),
  updateBranch: (tenantId, branchId, payload) => apiRequest(`/tenants/${tenantId}/branches/${branchId}`, 'PUT', payload),
  setBranchStatus: (tenantId, branchId, status) => apiRequest(`/tenants/${tenantId}/branches/${branchId}/status`, 'PATCH', { status }),
  teamInvitations: () => apiFetch('/team/invitations'),
  products: () => apiFetch('/products'),
  branches: (tenantId) => apiFetch(`/tenants/${tenantId}/branches`),
  stock: (branchId) => apiFetch(`/inventory/branches/${branchId}/stock`),
  branchMovements: (branchId) => apiFetch(`/inventory/branches/${branchId}/movements`),
  createProduct: (payload) => apiRequest('/products', 'POST', payload),
  updateProduct: (productId, payload) => apiRequest(`/products/${productId}`, 'PUT', payload),
  changeProductStatus: (productId, status) => apiRequest(`/products/${productId}/status`, 'PATCH', { status }),
  createBranch: (tenantId, payload) => apiRequest(`/tenants/${tenantId}/branches`, 'POST', payload),
  receiveStock: (payload) => apiRequest('/inventory/receipts', 'POST', payload),
  adjustStock: (payload) => apiRequest('/inventory/adjustments', 'POST', payload),
  teamUsers: ({ search = '', role = '', status = '', page = 0, size = 100 } = {}) => {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    if (search) params.set('search', search)
    if (role) params.set('role', role)
    if (status) params.set('status', status)
    return apiFetchCollection(`/team/users?${params.toString()}`)
  },
  createTeamInvitation: (payload) => apiRequest('/team/invitations', 'POST', payload),
  updateTeamUserRole: (userId, role) => apiRequest(`/team/users/${userId}/role`, 'PATCH', { role }),
  updateTeamUserBranches: (userId, branchIds) => apiRequest(`/team/users/${userId}/branches`, 'PUT', { branchIds }),
  updateTeamUserStatus: (userId, status) => apiRequest(`/team/users/${userId}/status`, 'PATCH', { status }),
  salesSummary: () => apiFetch('/sales/summary'),
  salesOrders: ({ search = '', status = '', page = 0, size = 20 } = {}) => { const params = new URLSearchParams({ page: String(page), size: String(size) }); if (search) params.set('search', search); if (status) params.set('status', status); return apiFetchCollection(`/sales/orders?${params.toString()}`) },
  salesOrder: (id) => apiFetch(`/sales/orders/${id}`),
  checkout: (payload) => apiRequest('/sales/checkout', 'POST', payload),
  updateOrderStatus: (id, status) => apiRequest(`/sales/orders/${id}/status`, 'PATCH', { status }),
  contacts: (type, { search = '', status = '', page = 0, size = 50 } = {}) => { const params = new URLSearchParams({ page: String(page), size: String(size) }); if (search) params.set('search', search); if (status) params.set('status', status); return apiFetchCollection(`/contacts/${type}?${params.toString()}`) },
  createContact: (type, payload) => apiRequest(`/contacts/${type}`, 'POST', payload),
  updateContact: (type, id, payload) => apiRequest(`/contacts/${type}/${id}`, 'PUT', payload),
  updateContactStatus: (type, id, status) => apiRequest(`/contacts/${type}/${id}/status?status=${status}`, 'PATCH'),
  report: (type, params = {}) => { const query = new URLSearchParams(); Object.entries(params).forEach(([key, value]) => { if (value) query.set(key, value) }); return apiFetch(`/reports/${type}${query.toString() ? `?${query}` : ''}`) },
  exportReport: (type = 'sales', branchId, filters = {}) => apiFetch(`/reports/export?${new URLSearchParams({ ...filters, type, ...(branchId ? { branchId } : {}) })}`),
}
