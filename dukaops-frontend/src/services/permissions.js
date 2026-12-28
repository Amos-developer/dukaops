export const businessAdmin = role => ['OWNER', 'ADMIN'].includes(role)
export const inventoryManager = role => ['OWNER', 'ADMIN', 'MANAGER'].includes(role)
export const canUsePurchases = inventoryManager
export const canManagePurchases = businessAdmin
export const canUseTransfers = inventoryManager
export const canApproveTransfers = businessAdmin
export const canManageCustomers = businessAdmin
export const canSelectSaleCustomer = role => ['OWNER', 'ADMIN', 'MANAGER', 'STAFF'].includes(role)
export const canViewProfit = inventoryManager
export const canManageProfit = businessAdmin
export const roleLabel = role => ({ OWNER: 'Owner', ADMIN: 'Admin', MANAGER: 'Manager', STAFF: 'Staff' }[role] || 'Account')
export const homePath = role => role === 'STAFF' ? '/inventory' : '/dashboard'
export const assignableRoles = role => role === 'OWNER' ? ['ADMIN', 'MANAGER', 'STAFF'] : role === 'ADMIN' ? ['MANAGER', 'STAFF'] : []
export const canManageMember = (actor, member) => Boolean(actor && member && businessAdmin(actor.role)
  && member.role !== 'OWNER' && member.id !== (actor.userId || actor.id)
  && (actor.role === 'OWNER' || ['MANAGER', 'STAFF'].includes(member.role)))
export function canAccessSettings(role, section) {
  if (!['OWNER', 'ADMIN', 'MANAGER', 'STAFF'].includes(role)) return false
  if (['profile', 'security'].includes(section)) return true
  if (section === 'subscription') return role === 'OWNER'
  return ['business', 'preferences', 'notifications', 'sms'].includes(section) && businessAdmin(role)
}
export function canVisit(role, path) {
  if (!['OWNER', 'ADMIN', 'MANAGER', 'STAFF'].includes(role)) return false
  const route = path.split(/[?#]/)[0].replace(/\/+$/, '') || '/'
  if (route === '/customers') return inventoryManager(role)
  if (['/team', '/customers'].some(base => route === base || route.startsWith(`${base}/`))) return businessAdmin(role)
  if (['/reports', '/branches', '/movements', '/products', '/dashboard'].some(base => route === base || route.startsWith(`${base}/`))) return inventoryManager(role)
  return ['/inventory', '/sales', '/settings', '/help'].includes(route)
}
