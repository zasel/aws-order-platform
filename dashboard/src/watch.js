import { getOrder, mergeOrder } from './graphql.js';
import { subscribeOrder } from './realtime.js';

export function watchOrder(config, orderId, handlers, dependencies = {}) {
  const subscribe = dependencies.subscribe ?? subscribeOrder;
  const query = dependencies.query ?? getOrder;
  let stopped = false, current = null, controller;
  function accept(incoming, source) {
    if (stopped || incoming?.orderId !== orderId) return;
    const next = mergeOrder(current, incoming);
    if (next !== current) { current = next; handlers.onOrder(current, source); }
  }
  const stopSubscription = subscribe(config, orderId, {
    getToken: handlers.getToken, onConnection: handlers.onConnection, onError: handlers.onError,
    onUpdate: value => accept(value, 'subscription'),
    onReady: async () => {
      controller?.abort(); const active = new AbortController(); controller = active;
      try {
        const value = await query(config, handlers.getToken(), orderId, active.signal);
        if (stopped || active.signal.aborted) return;
        if (value) accept(value, 'snapshot');
        else if (!current) handlers.onOrder(null, 'snapshot');
      } catch (error) {
        if (!stopped && !active.signal.aborted) handlers.onError(new Error('Snapshot unavailable. Check your session or reconnect.'));
      }
    },
  });
  return () => { stopped = true; controller?.abort(); stopSubscription(); };
}
