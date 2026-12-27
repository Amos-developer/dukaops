// Public demonstration data only. This studio never signs in or writes to the API.
export const user = { tenantId: 'preview-workspace', fullName: 'Demo Operator', email: 'demo@example.com', role: 'OWNER' }
export const branches = [
  { id: 'main', name: 'Main branch', isMain: true, status: 'ACTIVE' },
  { id: 'city', name: 'City Centre', status: 'ACTIVE' },
  { id: 'north', name: 'North branch', status: 'ACTIVE' },
]
export const products = [
  ['rice', 'Basmati Rice 5kg', 'GRC-001', 18500, 'Groceries'],
  ['oil', 'Sunflower Oil 1L', 'GRC-002', 6500, 'Groceries'],
  ['flour', 'Wheat Flour 2kg', 'GRC-003', 4200, 'Groceries'],
  ['tea', 'Black Tea 250g', 'BEV-001', 5500, 'Beverages'],
  ['coffee', 'Ground Coffee 500g', 'BEV-002', 14000, 'Beverages'],
  ['soap', 'Hand Soap 500ml', 'HOM-001', 4500, 'Household'],
  ['sugar', 'Brown Sugar 1kg', 'GRC-004', 3200, 'Groceries'],
  ['water', 'Drinking Water 1.5L', 'BEV-003', 1500, 'Beverages'],
].map(([id, name, sku, unitPrice, categoryName]) => ({ id, name, sku, unitPrice, categoryName, categoryId: categoryName.toLowerCase(), status: 'ACTIVE' }))
const captureDay = new Date().toISOString().slice(0, 10)
export const stock = products.map((product, index) => {
  const branch = branches[index % branches.length]
  const quantity = index === 1 || index === 4 ? 8 : 56 + index * 17
  return { id: `${branch.id}-${product.id}`, branchId: branch.id, productId: product.id, productName: product.name, sku: product.sku, quantity, reorderLevel: 25, lowStock: quantity < 25, updatedAt: `${captureDay}T09:30:00` }
})
export const movements = Array.from({ length: 18 }, (_, index) => {
  const product = products[index % products.length]
  const branch = branches[index % branches.length]
  const adjustment = index % 4 === 2
  return { id: `movement-${index}`, branchId: branch.id, branchName: branch.name, productId: product.id, productName: product.name, sku: product.sku, movementType: adjustment ? 'ADJUSTMENT' : 'RECEIPT', quantityChange: adjustment ? -4 : 24 + index * 2, quantityAfter: 84 + index * 6, reference: `${adjustment ? 'ADJ' : 'RCV'}-2026-${String(128 - index).padStart(4, '0')}`, notes: adjustment ? 'Stock count correction' : 'Supplier delivery', createdAt: `${captureDay}T${String(10 - Math.floor(index / 6)).padStart(2, '0')}:${String(50 - (index % 6) * 8).padStart(2, '0')}:00` }
})
export const inventory = { branches, products, stock, movements, selectedBranch: branches[0] }
export const dashboard = { ...inventory, user, stockByBranch: branches.map(branch => ({ ...branch, stock: stock.filter(item => item.branchId === branch.id) })) }
export const categoryInventory = {
  totalQuantity: stock.reduce((sum, item) => sum + item.quantity, 0),
  categories: ['Groceries', 'Beverages', 'Household'].map(name => ({ categoryId: name.toLowerCase(), name, quantity: stock.filter(item => products.find(product => product.id === item.productId).categoryName === name).reduce((sum, item) => sum + item.quantity, 0) })),
}
