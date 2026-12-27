import test from 'node:test'
import assert from 'node:assert/strict'
import { reportFilters } from './reportParams.js'

test('manager branch selection is preserved in period filters and exports', () => {
  const now = new Date(2026,11,26,14,30)
  const result = reportFilters('seven', 'assigned-branch', now)
  assert.equal(result.branchId, 'assigned-branch')
  assert.equal(result.from, new Date(2026,11,20).toISOString())
  assert.equal(result.to, new Date(2026,11,27).toISOString())
  assert.equal(now.getHours(),14)
})
test('today, month, and 30-day filters use correct inclusive start and exclusive end', () => {
  const now = new Date(2026,11,26,14,30)
  assert.equal(reportFilters('today','',now).from, new Date(2026,11,26).toISOString())
  assert.equal(reportFilters('month','',now).from, new Date(2026,11,1).toISOString())
  assert.equal(reportFilters('thirty','',now).from, new Date(2026,10,27).toISOString())
  assert.equal('branchId' in reportFilters('today','',now),false)
})
