import { api } from './api'
import { formatDay } from './dates'

/** A week's order status: { start, skipped, autoPicked, order: null | { placedAt, placedBy, store, ... } }. */
export async function loadWeekStatus(start) {
  const { data } = await api.get(`/api/weeks/${start}`)
  return data
}

export function emptyStatus(start) {
  return { start, skipped: false, autoPicked: false, order: null }
}

/** "$142.50" */
export function money(value) {
  if (value === null || value === undefined || value === '') return ''
  return Number(value).toLocaleString(undefined, { style: 'currency', currency: 'USD' })
}

/** The order's details as short phrases: "Giant", "Order #A-123", "$142.50", "Arriving Mon, Dec 7". */
export function orderFacts(order) {
  if (!order) return []
  const facts = []
  if (order.store) facts.push(order.store)
  if (order.orderNumber) facts.push(`Order #${order.orderNumber.replace(/^#/, '')}`)
  if (order.total !== null && order.total !== undefined) facts.push(money(order.total))
  if (order.expected) facts.push(`Arriving ${formatDay(order.expected)}`)
  return facts
}

/** "Placed Dec 5 by Tom" */
export function placedText(order) {
  if (!order) return ''
  const when = order.placedAt ? formatDay(order.placedAt.slice(0, 10), { month: 'short', day: 'numeric' }) : ''
  return `Placed${when ? ` ${when}` : ''}${order.placedBy ? ` by ${order.placedBy}` : ''}`
}
