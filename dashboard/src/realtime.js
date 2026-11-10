import { base64url } from './auth.js';
import { ON_ORDER_UPDATE } from './graphql.js';

/** AppSync's GraphQL real-time protocol, including per-subscription start_ack. */
export function subscribeOrder(config, orderId, handlers, WebSocketImpl = WebSocket) {
  const graphql = new URL(config.graphqlUrl);
  const realtime = new URL(config.graphqlUrl);
  realtime.protocol = 'wss:';
  realtime.hostname = graphql.hostname.replace('.appsync-api.', '.appsync-realtime-api.');
  let socket, stopped = false, ready = false, attempts = 0, retryTimer, deadline;
  const id = crypto.randomUUID();
  const clear = () => clearTimeout(deadline);
  const arm = (ms, ws) => { clear(); deadline = setTimeout(() => { if (!stopped && socket === ws) ws.close(); }, ms); };
  function connect() {
    if (stopped) return;
    let token;
    try { token = handlers.getToken(); } catch { handlers.onError(new Error('Your session has ended. Sign in to reconnect.')); return; }
    const authorization = { host: graphql.host, Authorization: token };
    ready = false;
    handlers.onConnection(attempts ? 'reconnecting' : 'connecting');
    // Credentials are in the auth subprotocol, not a URL/query string or application log.
    const ws = new WebSocketImpl(realtime.href, ['graphql-ws', `header-${base64url(new TextEncoder().encode(JSON.stringify(authorization)))}`]);
    socket = ws;
    let keepalive = 300000;
    arm(15000, ws);
    ws.onopen = () => { if (!stopped && socket === ws) ws.send(JSON.stringify({ type: 'connection_init' })); };
    ws.onmessage = event => {
      if (stopped || socket !== ws) return;
      let message;
      try { message = JSON.parse(event.data); } catch { ws.close(); return; }
      if (message.type === 'connection_ack') {
        if (Number.isFinite(message.payload?.connectionTimeoutMs)) keepalive = Math.max(1000, Math.min(message.payload.connectionTimeoutMs, 600000));
        handlers.onConnection('subscribing');
        ws.send(JSON.stringify({ id, type: 'start', payload: {
          data: JSON.stringify({ query: ON_ORDER_UPDATE, variables: { orderId } }), extensions: { authorization },
        } }));
        arm(15000, ws);
      } else if (message.type === 'ka') {
        arm(ready ? keepalive : 15000, ws);
      } else if (message.type === 'start_ack' && message.id === id && !ready) {
        ready = true; attempts = 0; arm(keepalive, ws); handlers.onConnection('live'); handlers.onReady();
      } else if (message.type === 'data' && message.id === id) {
        if (message.payload?.errors?.length) handlers.onError(new Error('A live update was rejected. Reconnect or sign in again.'));
        else if (message.payload?.data?.onOrderUpdate) handlers.onUpdate(message.payload.data.onOrderUpdate);
      } else if (['error', 'connection_error', 'complete'].includes(message.type)) {
        handlers.onError(new Error('Live connection ended. Reconnecting; sign in again if your session expired.'));
        ws.close();
      }
    };
    ws.onerror = () => { if (!stopped && socket === ws) ws.close(); };
    ws.onclose = () => {
      if (stopped || socket !== ws) return;
      clear(); ready = false; handlers.onConnection('reconnecting');
      if (++attempts > 5) { handlers.onConnection('closed'); handlers.onError(new Error('Live connection is unavailable. Select Watch order to reconnect.')); return; }
      retryTimer = setTimeout(connect, Math.min(1000 * 2 ** (attempts - 1), 30000));
    };
  }
  connect();
  return () => {
    stopped = true; clear(); clearTimeout(retryTimer);
    if (socket?.readyState === WebSocketImpl.OPEN && ready) socket.send(JSON.stringify({ id, type: 'stop' }));
    socket?.close();
  };
}
