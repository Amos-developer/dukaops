import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { useIsFetching, useQuery } from '@tanstack/react-query'
import { Boxes, Building2, ChevronRight, FileBarChart2, HelpCircle, LayoutDashboard, LogOut, Menu, Package, PanelLeftClose, PanelLeftOpen, Settings, ShoppingCart, Store, Users, X } from 'lucide-react'
import BrandLogo from '../branding/BrandLogo'
import { api, clearCredentials } from '../../services/api'
import { businessAdmin, canVisit, homePath, roleLabel } from '../../services/permissions'
import './app-shell.css'

const navGroups = [
  { label: 'Workspace', items: [{ label: 'Dashboard', path: '/dashboard', icon: LayoutDashboard }] },
  { label: 'Operations', items: [
    { label: 'Inventory', path: '/inventory', icon: Boxes },
    { label: 'Products', path: '/products', icon: Package },
    { label: 'Stock movements', path: '/movements', icon: FileBarChart2 },
    { label: 'Sales & orders', path: '/sales', icon: ShoppingCart },
  ] },
  { label: 'Business', items: [
    { label: 'Branches', path: '/branches', icon: Store },
    { label: 'Team & users', path: '/team', icon: Users },
    { label: 'Customers & suppliers', path: '/customers', icon: Users },
    { label: 'Reports', path: '/reports', icon: FileBarChart2 },
  ] },
]

export default function AppShell({ children }) {
  const location = useLocation()
  const session = useQuery({ queryKey: ['session'], queryFn: api.currentUser })
  const account = session.data
  const business = useQuery({ queryKey: ['settings', 'business'], queryFn: () => api.settings('business'), enabled: Boolean(account) })
  const profile = useQuery({ queryKey: ['settings', 'profile'], queryFn: () => api.settings('profile'), enabled: Boolean(account) })
  const branches = useQuery({ queryKey: ['workspace-branches', account?.tenantId], queryFn: () => api.branches(account.tenantId), enabled: Boolean(account?.tenantId) })
  const [collapsed, setCollapsed] = useState(false)
  const [mobileOpen, setMobileOpen] = useState(false)
  const isFetching = useIsFetching() > 0
  const groups = navGroups.map(group => ({ ...group, items: group.items.filter(item => canVisit(account?.role, item.path)) })).filter(group => group.items.length)
  const currentPage = navGroups.flatMap(group => group.items).find(item => location.pathname === item.path || location.pathname.startsWith(`${item.path}/`))?.label
    || (location.pathname === '/settings' ? 'Settings' : 'Help center')
  const displayName = profile.data?.fullName || account?.email || 'Account'
  const initials = displayName.split(/[\s@]+/).filter(Boolean).slice(0, 2).map(part => part[0]).join('').toUpperCase()
  const scope = businessAdmin(account?.role) ? 'All branches' : branches.data?.length ? `${branches.data.length} assigned ${branches.data.length === 1 ? 'branch' : 'branches'}` : branches.isPending ? 'Loading branch access' : 'Awaiting branch access'
  const logout = () => { clearCredentials(); window.location.href = '/login' }

  useEffect(() => { setMobileOpen(false) }, [location.pathname])
  useEffect(() => {
    if (!mobileOpen) return
    const close = event => { if (event.key === 'Escape') setMobileOpen(false) }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [mobileOpen])

  const navLink = ({ label, path, icon: Icon }) => <NavLink to={path} className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`} key={path} title={collapsed ? label : undefined} aria-label={collapsed ? label : undefined} onClick={() => setMobileOpen(false)}><Icon size={18} /><span>{label}</span><ChevronRight className="nav-chevron" size={14} /></NavLink>

  return <div className="app-shell">
    <aside id="workspace-navigation" className={`sidebar ${collapsed ? 'sidebar-collapsed' : ''} ${mobileOpen ? 'sidebar-mobile-open' : ''}`} aria-label="Workspace navigation">
      <div className="brand-row"><Link to={homePath(account?.role)} className="brand-link" aria-label="DukaOps workspace"><BrandLogo variant="inverse" iconOnly={collapsed} size={collapsed ? 32 : 36} /></Link><button className="icon-btn sidebar-close" onClick={() => setMobileOpen(false)} aria-label="Close menu"><X size={18} /></button></div>
      <div className="workspace-access"><span>{roleLabel(account?.role)} workspace</span><small>{scope}</small></div>
      <nav className="main-nav" aria-label="Main navigation">{groups.map(group => <div className="nav-group" key={group.label}><div className="workspace-label"><span>{group.label}</span></div>{group.items.map(item => navLink(item.path === '/customers' && account?.role === 'MANAGER' ? { ...item, label: 'Suppliers' } : item))}</div>)}</nav>
      <div className="sidebar-bottom"><div className="workspace-label"><span>Account</span></div>{navLink({ label: businessAdmin(account?.role) ? 'Settings' : 'My account', path: '/settings', icon: Settings })}{navLink({ label: 'Help center', path: '/help', icon: HelpCircle })}<button className="nav-item logout" onClick={logout} title={collapsed ? 'Log out' : undefined} aria-label="Log out"><LogOut size={18} /><span>Log out</span></button></div>
      <button className="collapse-btn" onClick={() => setCollapsed(value => !value)} aria-label={collapsed ? 'Expand navigation' : 'Collapse navigation'}>{collapsed ? <PanelLeftOpen size={18} /> : <PanelLeftClose size={18} />}<span>{collapsed ? 'Expand' : 'Collapse'}</span></button>
    </aside>
    {mobileOpen && <button className="sidebar-backdrop" onClick={() => setMobileOpen(false)} aria-label="Close navigation" />}
    <main className={`main-content ${collapsed ? 'main-expanded' : ''}`}>
      <header className="topbar workspace-header"><div className={`topbar-progress ${isFetching ? 'visible' : ''}`} aria-hidden="true" /><button className="icon-btn mobile-menu" onClick={() => setMobileOpen(true)} aria-label="Open menu" aria-controls="workspace-navigation" aria-expanded={mobileOpen}><Menu size={21} /></button>
        <div className="workspace-heading"><strong>{business.data?.businessName || 'DukaOps'}</strong><span>{location.pathname === '/customers' && account?.role === 'MANAGER' ? 'Suppliers' : currentPage}</span></div>
        <span className="workspace-scope"><Building2 size={14} />{scope}</span>
        <Link className="workspace-profile" to="/settings?section=profile" aria-label={`Account settings for ${displayName}`}><span className="avatar">{initials || 'U'}</span><span className="workspace-profile-copy"><strong>{displayName}</strong><small>{roleLabel(account?.role)}</small></span></Link>
        <button className="logout-top" onClick={logout} aria-label="Log out"><LogOut size={17} /><span>Log out</span></button>
      </header>
      <div className="page-content">{children || <Outlet />}</div>
    </main>
  </div>
}
