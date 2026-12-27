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
