import test from 'node:test'
import assert from 'node:assert/strict'
import { api } from './api.js'

function mockRequest(t, body, status = 200, contentType = 'text/csv') {
  const originalFetch = globalThis.fetch
  const originalSession = globalThis.sessionStorage
  const originalLocal = globalThis.localStorage
  globalThis.sessionStorage = { getItem: () => JSON.stringify({ email: 'test@example.com', password: 'test-password' }) }
  globalThis.localStorage = { getItem: () => null }
  const requests = []
  globalThis.fetch = async (url, options) => { requests.push({ url, options }); return new Response(body, { status, headers: { 'content-type': contentType } }) }
  t.after(() => { globalThis.fetch = originalFetch; globalThis.sessionStorage = originalSession; globalThis.localStorage = originalLocal })
  return requests
}

test('profit reports preserve inclusive calendar dates, branch scope and expense paging', async t => {
  const requests = mockRequest(t, '{}', 200, 'application/json')
  const filters = { branchId:'assigned-branch',from:'2020-01-01',to:'2020-01-31' }
  await api.profit(filters)
  await api.profitExpenses({...filters,page:2,includeVoided:true})
  await api.missingSaleCosts({...filters,page:1})
  assert.equal(new URL(requests[0].url).pathname, '/api/reports/profit')
  for(const request of requests) {
    const url = new URL(request.url)
    assert.equal(url.searchParams.get('branchId'), filters.branchId)
    assert.equal(url.searchParams.get('from'), filters.from)
    assert.equal(url.searchParams.get('to'), filters.to)
  }
  assert.equal(new URL(requests[1].url).searchParams.get('includeVoided'), 'true')
  assert.equal(new URL(requests[1].url).searchParams.get('page'), '2')
})

test('expense retries retain their key and cost corrections preserve verified zero cost', async t => {
  const requests = mockRequest(t, '{}', 200, 'application/json')
  const expense = {requestKey:'retry-key',branchId:'branch',incurredOn:'2020-01-10',amount:'10.25',description:'Rent',category:'RENT'}
  await api.createExpense(expense)
  await api.voidExpense('expense-id', 'Duplicate receipt')
  await api.recordSaleCost('item-id', {unitCost:'0',reason:'Verified invoice'})
  assert.deepEqual(JSON.parse(requests[0].options.body), expense)
  assert.deepEqual(JSON.parse(requests[1].options.body), {reason:'Duplicate receipt'})
  assert.equal(requests[2].options.method, 'PUT')
  assert.deepEqual(JSON.parse(requests[2].options.body), {unitCost:'0',reason:'Verified invoice'})
})

test('immutable cost conflicts show the server explanation', async t => {
  mockRequest(t, '{"message":"This sale already has a recorded cost."}', 409, 'application/json')
  await assert.rejects(api.recordSaleCost('item', {unitCost:3,reason:'Invoice'}), /already has a recorded cost/)
})

test('invalid profit date ranges show a useful read error', async t => {
  mockRequest(t, '{"message":"Choose a valid date range of up to 366 days."}', 400, 'application/json')
  await assert.rejects(api.profit({from:'2020-02-01',to:'2020-01-01'}), /valid date range/)
})
test('CSV downloads stay text and preserve the selected branch and date range', async t => {
  const csv = 'id,customer,total\norder,Example,10\n'
  const requests = mockRequest(t, csv)
  const result = await api.exportReport('sales', 'assigned-branch', { from: '2026-12-01T00:00:00.000Z', to: '2027-01-01T00:00:00.000Z' })
  assert.equal(result, csv)
  const url = new URL(requests[0].url)
  assert.equal(url.searchParams.get('branchId'), 'assigned-branch')
  assert.equal(url.searchParams.get('from'), '2026-12-01T00:00:00.000Z')
  assert.equal(url.searchParams.get('to'), '2027-01-01T00:00:00.000Z')
  assert.equal(requests[0].options.headers.Authorization, `Basic ${btoa('test@example.com:test-password')}`)
})
test('JSON endpoints still decode structured responses', async t => {
  mockRequest(t, JSON.stringify({ role: 'STAFF' }), 200, 'application/json')
  assert.deepEqual(await api.currentUser(), { role: 'STAFF' })
})
test('forbidden downloads report the access error', async t => {
  mockRequest(t, '', 403)
  await assert.rejects(api.exportReport(), /permission/)
})

test('purchase receipts retain the retry key and quantities supplied by the form', async t => {
  const requests = mockRequest(t, JSON.stringify({ id: 'purchase-id', status: 'PARTIAL' }), 200, 'application/json')
  const payload = { requestKey: 'retry-id', items: [{ productId: 'product-id', quantity: '2.125' }] }
  await api.receivePurchase('purchase-id', payload)
  assert.equal(new URL(requests[0].url).pathname, '/api/purchases/purchase-id/receipts')
  assert.equal(requests[0].options.method, 'POST')
  assert.deepEqual(JSON.parse(requests[0].options.body), payload)
})

test('purchase conflicts show the backend explanation', async t => {
  mockRequest(t, JSON.stringify({ message: 'Only unreceived, unpaid orders can be cancelled.' }), 409, 'application/json')
  await assert.rejects(api.cancelPurchase('purchase-id'), /Only unreceived, unpaid orders/)
})
test('transfer dispatch and receipt requests preserve their operation keys', async t => {
  const requests = mockRequest(t, JSON.stringify({ id:'transfer-id' }), 200, 'application/json')
  await api.dispatchTransfer('transfer-id', { requestKey:'dispatch-key' })
  const receipt = { requestKey:'receipt-key', notes:'Partial delivery', items:[{ productId:'product-id', quantity:'1.125' }] }
  await api.receiveTransfer('transfer-id', receipt)
  assert.equal(new URL(requests[0].url).pathname, '/api/transfers/transfer-id/dispatch')
  assert.deepEqual(JSON.parse(requests[0].options.body), { requestKey:'dispatch-key' })
  assert.equal(new URL(requests[1].url).pathname, '/api/transfers/transfer-id/receipts')
  assert.deepEqual(JSON.parse(requests[1].options.body), receipt)
})
test('transfer filters and source stock requests use the selected branch', async t => {
  const requests = mockRequest(t, '{}', 200, 'application/json')
  await api.transfers({ branchId:'assigned-branch', status:'IN_TRANSIT', search:'City', page:2 })
  await api.transferOptions('assigned-branch')
  const url = new URL(requests[0].url)
  assert.equal(url.searchParams.get('branchId'), 'assigned-branch')
  assert.equal(url.searchParams.get('status'), 'IN_TRANSIT')
  assert.equal(url.searchParams.get('page'), '2')
  assert.equal(new URL(requests[1].url).searchParams.get('sourceBranchId'), 'assigned-branch')
})
test('transfer shortages show a useful backend explanation', async t => {
  mockRequest(t, JSON.stringify({ message:'Insufficient source stock. Refresh stock and try again.' }), 400, 'application/json')
  await assert.rejects(api.dispatchTransfer('transfer-id', { requestKey:'retry' }), /Insufficient source stock/)
})
test('customer directory fetches one server page with all selected filters', async t => {
  const requests = mockRequest(t, JSON.stringify({ content:[], totalPages:3, totalElements:24 }), 200, 'application/json')
  await api.customers({ search:'0712', status:'ACTIVE', sort:'spending', page:1 })
  assert.equal(requests.length, 1)
  const url = new URL(requests[0].url)
  assert.equal(url.searchParams.get('size'), '10')
  assert.equal(url.searchParams.get('page'), '1')
  assert.equal(url.searchParams.get('status'), 'ACTIVE')
  assert.equal(url.searchParams.get('sort'), 'spending')
  assert.equal(url.searchParams.get('search'), '0712')
})
test('point of sale customer search retains branch scope and explicit search', async t => {
  const requests = mockRequest(t, '{"content":[]}', 200, 'application/json')
  await api.saleCustomers({ branchId:'assigned-branch', search:'Asha', page:2 })
  const url = new URL(requests[0].url)
  assert.equal(url.pathname, '/api/sales/customers')
  assert.equal(url.searchParams.get('branchId'), 'assigned-branch')
  assert.equal(url.searchParams.get('search'), 'Asha')
  assert.equal(url.searchParams.get('page'), '2')
})
test('historical linking submits only the explicitly chosen customer', async t => {
  const requests = mockRequest(t, '{"customerId":"chosen-customer"}', 200, 'application/json')
  await api.linkSaleCustomer('sale-id', 'chosen-customer')
  assert.equal(new URL(requests[0].url).pathname, '/api/sales/orders/sale-id/customer')
  assert.equal(requests[0].options.method, 'PUT')
  assert.deepEqual(JSON.parse(requests[0].options.body), { customerId:'chosen-customer' })
})
test('purchase history preserves customer identity, page and status', async t => {
  const requests = mockRequest(t, '{"content":[]}', 200, 'application/json')
  await api.customerHistory('customer-id', { page:1, status:'COMPLETED' })
  const url = new URL(requests[0].url)
  assert.equal(url.pathname, '/api/contacts/customers/customer-id/sales')
  assert.equal(url.searchParams.get('page'), '1')
  assert.equal(url.searchParams.get('status'), 'COMPLETED')
})
test('a sale already linked to another customer reports the conflict', async t => {
  mockRequest(t, '{"message":"This sale is already linked to another customer."}', 409, 'application/json')
  await assert.rejects(api.linkSaleCustomer('sale-id', 'different-id'), /already linked to another customer/)
})
