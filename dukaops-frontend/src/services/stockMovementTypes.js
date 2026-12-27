export const stockMovementLabel = type => ({
  RECEIPT: 'Stock received', SALE: 'Stock sold', ADJUSTMENT: 'Stock adjusted',
  TRANSFER_IN: 'Transfer received', TRANSFER_OUT: 'Transfer dispatched',
}[type] || 'Stock movement')
