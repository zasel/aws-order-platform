export const ORDER_FIELDS = 'orderId customerId productId quantity price status eventId updatedAt';
export const GET_ORDER = `query GetOrder($orderId: ID!) { getOrder(orderId: $orderId) { ${ORDER_FIELDS} } }`;
export const ON_ORDER_UPDATE = `subscription OnOrderUpdate($orderId: ID!) { onOrderUpdate(orderId: $orderId) { ${ORDER_FIELDS} } }`;

export async function getOrder(config, token, orderId, signal) {
  const response = await fetch(config.graphqlUrl, { method: 'POST', signal,
    headers: { 'Content-Type': 'application/json', Authorization: token },
    body: JSON.stringify({ query: GET_ORDER, variables: { orderId } }),
  });
  if (!response.ok) throw new Error('Order query failed. Check your session and connection.');
  const body = await response.json();
  if (body.errors?.length || !body.data) throw new Error('The order query was rejected. Check your session.');
  return body.data.getOrder;
}

export function mergeOrder(current, incoming) {
  if (!incoming || (current && incoming.orderId !== current.orderId)) return current;
  if (!['PENDING', 'PROCESSED'].includes(incoming.status)) return current;
  if (current?.eventId && incoming.eventId === current.eventId) return current;
  if (current?.status === 'PROCESSED' && incoming.status === 'PENDING') return current;
  if (current?.updatedAt && incoming.updatedAt && Date.parse(incoming.updatedAt) < Date.parse(current.updatedAt)) return current;
  return { ...current, ...incoming, eventId: incoming.eventId ?? current?.eventId ?? null,
    updatedAt: incoming.updatedAt ?? current?.updatedAt ?? null };
}
