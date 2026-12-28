import test from 'node:test'
import assert from 'node:assert/strict'
import { assignableRoles, canAccessSettings, canManageMember, canVisit, homePath, canUsePurchases, canManagePurchases, canUseTransfers, canApproveTransfers, canManageCustomers, canSelectSaleCustomer, canViewProfit, canManageProfit } from './permissions.js'

test('profit readers include managers, but expense and historical cost management stays administrative', () => {
  for (const role of ['OWNER','ADMIN','MANAGER','STAFF',undefined,'SUPER_ADMIN']) {
    assert.equal(canViewProfit(role), ['OWNER','ADMIN','MANAGER'].includes(role))
    assert.equal(canManageProfit(role), ['OWNER','ADMIN'].includes(role))
  }
})

const matrix = {
  OWNER: ['/dashboard','/inventory','/products','/movements','/sales','/branches','/team','/customers','/reports','/settings','/help'],
  ADMIN: ['/dashboard','/inventory','/products','/movements','/sales','/branches','/team','/customers','/reports','/settings','/help'],
  MANAGER: ['/dashboard','/inventory','/products','/movements','/sales','/branches','/customers','/reports','/settings','/help'],
  STAFF: ['/inventory','/sales','/settings','/help'],
}
test('customer profiles and spending stay administrative while each sales role can select customers', () => {
  for (const role of ['OWNER','ADMIN','MANAGER','STAFF',undefined,'SUPER_ADMIN']) {
    assert.equal(canManageCustomers(role), ['OWNER','ADMIN'].includes(role))
    assert.equal(canSelectSaleCustomer(role), ['OWNER','ADMIN','MANAGER','STAFF'].includes(role))
  }
})
test('purchase access distinguishes receiving from order and payment management', () => {
  for (const role of ['OWNER','ADMIN','MANAGER','STAFF',undefined]) {
    assert.equal(canUsePurchases(role), ['OWNER','ADMIN','MANAGER'].includes(role))
    assert.equal(canManagePurchases(role), ['OWNER','ADMIN'].includes(role))
  }
})
test('transfers require an inventory operator and approvals require a business administrator', () => {
  for (const role of ['OWNER','ADMIN','MANAGER','STAFF',undefined]) {
    assert.equal(canUseTransfers(role), ['OWNER','ADMIN','MANAGER'].includes(role))
    assert.equal(canApproveTransfers(role), ['OWNER','ADMIN'].includes(role))
  }
})
for (const [role, allowed] of Object.entries(matrix)) {
  test(`${role} can visit only its permitted pages`, () => {
    for (const route of matrix.OWNER) assert.equal(canVisit(role, route), allowed.includes(route), `${role}: ${route}`)
    assert.equal(canVisit(role, '/branches/branch-id'), allowed.includes('/branches'))
    assert.equal(canVisit(role, '/team/privileged-user'), allowed.includes('/team'))
    assert.equal(canVisit(role, '/customers/hidden'), ['OWNER','ADMIN'].includes(role))
    assert.equal(canVisit(role, '/unknown'), false)
    assert.equal(canVisit(role, `${homePath(role)}?view=current`), true)
  })
  test(`${role} retains personal settings without seeing restricted business settings`, () => {
    for (const section of ['profile','security']) assert.equal(canAccessSettings(role, section), true)
    for (const section of ['business','preferences','notifications','sms']) assert.equal(canAccessSettings(role, section), ['OWNER','ADMIN'].includes(role))
    assert.equal(canAccessSettings(role, 'subscription'), role === 'OWNER')
    assert.equal(canAccessSettings(role, 'unknown'), false)
  })
}
test('unknown roles and anonymous users do not receive route access', () => {
  for (const role of [undefined,null,'SUPER_ADMIN','']) assert.equal(canVisit(role, '/inventory'), false)
})
test('admins manage delegated roles, owners manage non-owner roles, and self changes stay protected', () => {
  const admin = { userId: 'admin', role: 'ADMIN' }, owner = { userId: 'owner', role: 'OWNER' }
  assert.deepEqual(assignableRoles('ADMIN'), ['MANAGER','STAFF'])
  assert.deepEqual(assignableRoles('OWNER'), ['ADMIN','MANAGER','STAFF'])
  for (const role of ['OWNER','ADMIN']) assert.equal(canManageMember(admin, { id: 'peer', role }), false)
  for (const role of ['MANAGER','STAFF']) assert.equal(canManageMember(admin, { id: 'peer', role }), true)
  assert.equal(canManageMember(owner, { id: 'peer', role: 'ADMIN' }), true)
  assert.equal(canManageMember(owner, { id: 'owner', role: 'OWNER' }), false)
  assert.equal(canManageMember(admin, { id: 'admin', role: 'ADMIN' }), false)
  assert.equal(canManageMember({ role: 'MANAGER' }, { id: 'staff', role: 'STAFF' }), false)
})
