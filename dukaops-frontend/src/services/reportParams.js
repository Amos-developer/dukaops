export function reportFilters(range, branchId, now = new Date()) {
  const from = new Date(now)
  from.setHours(0, 0, 0, 0)
  if (range === 'seven') from.setDate(from.getDate() - 6)
  else if (range === 'thirty') from.setDate(from.getDate() - 29)
  else if (range === 'month') from.setDate(1)
  const to = new Date(now)
  to.setHours(0, 0, 0, 0)
  to.setDate(to.getDate() + 1)
  return { ...(branchId ? { branchId } : {}), from: from.toISOString(), to: to.toISOString() }
}
