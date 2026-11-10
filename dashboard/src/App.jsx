import React, { useEffect, useRef, useState } from 'react';
import { sessionToken, signIn, signOut } from './auth.js';
import { watchOrder } from './watch.js';

export function Dashboard({ config, auth = { sessionToken, signIn, signOut }, watch = watchOrder }) {
  const [signedIn] = useState(() => { try { auth.sessionToken(config); return true; } catch { return false; } });
  const [id, setId] = useState(''), [watching, setWatching] = useState('');
  const [order, setOrder] = useState(null), [connection, setConnection] = useState('idle');
  const [error, setError] = useState(''), [notFound, setNotFound] = useState(false), [timeline, setTimeline] = useState([]);
  const stop = useRef(() => {});
  useEffect(() => () => stop.current(), []);

  function start(event) {
    event.preventDefault();
    const orderId = id.trim();
    if (!orderId || orderId.length > 256) { setError('Enter an order ID, up to 256 characters.'); return; }
    stop.current(); setOrder(null); setTimeline([]); setNotFound(false); setError(''); setWatching(orderId);
    stop.current = watch(config, orderId, {
      getToken: () => auth.sessionToken(config), onConnection: setConnection,
      onError: e => setError(e.message),
      onOrder: (value, source) => {
        setOrder(value); setNotFound(!value); setError('');
        if (value) setTimeline(history => history.at(-1)?.status === value.status ? history :
          [...history, { status: value.status, source, time: new Date().toLocaleTimeString() }].slice(-16));
      },
    });
  }
  async function login() { try { await auth.signIn(config); } catch { setError('Sign-in could not start. Check configuration and browser storage.'); } }
  return <main className="shell">
    <header className="topbar"><a className="brand" href="/" aria-label="Order Platform home"><span className="brand-mark">OP</span> Order Platform</a>
      <div className="account">{signedIn ? <><span className="account-label">Cognito session</span><button className="quiet" onClick={() => { stop.current(); auth.signOut(config); }}>Sign out</button></> : <button onClick={login}>Sign in securely</button>}</div>
    </header>
    <section className="intro"><span className="eyebrow">OPERATIONS / LIVE ORDERS</span><h1>Every order.<br /><span>As it happens.</span></h1>
      <p>Look up an order and follow its progress. Updates arrive live, without refreshing the page.</p></section>
    <section className="workspace">
      <aside className="lookup panel"><span className="section-label">01 / FIND AN ORDER</span><h2>What are we tracking?</h2>
        <form onSubmit={start}><label htmlFor="order-id">Order ID</label><input id="order-id" value={id} onChange={e => setId(e.target.value)} placeholder="Paste the ID from your order" maxLength={256} disabled={!signedIn} autoComplete="off" />
          <button type="submit" className="primary" disabled={!signedIn}>Watch order <span aria-hidden="true">↗</span></button></form>
        {!signedIn && <div className="notice"><strong>Sign-in required.</strong><p>Sign in with your Cognito account to open an order and receive updates.</p><button className="text-button" onClick={login}>Continue to sign in →</button></div>}
        <div className="live-note"><span className="signal" /><div><strong>One connection. Live updates.</strong><p>No repeated order requests. A snapshot loads when the live connection is ready.</p></div></div>
      </aside>
      <section className="detail panel" aria-label="Order details"><div className="detail-heading"><span className="section-label">02 / ORDER ACTIVITY</span><span className={`connection ${connection}`} role="status"><span className="dot" />{({ idle: 'Not connected', connecting: 'Connecting', subscribing: 'Subscribing', live: 'Live', reconnecting: 'Reconnecting', closed: 'Disconnected' })[connection] ?? connection}</span></div>
        {error && <div className="error" role="alert">{error}<button className="text-button" onClick={login}>Sign in again</button></div>}
        {!order ? <div className="empty"><div className="empty-icon" aria-hidden="true">◎</div><h2>{notFound ? 'No order found' : watching ? 'Opening your order' : 'Ready when you are'}</h2><p>{notFound ? 'Check the ID. The live connection stays open for this order.' : watching ? 'Waiting for the connection and current order details.' : 'Enter an order ID to see its details and live activity.'}</p></div> : <>
          <div className="order-title"><div><span className="muted-label">ORDER</span><h2 className="order-id">{order.orderId}</h2></div><span className={`status-badge ${order.status.toLowerCase()}`}>{order.status === 'PROCESSED' ? 'Processed' : 'Pending'}</span></div>
          <div className="summary"><div><span>Customer</span><strong>{order.customerId}</strong></div><div><span>Product</span><strong>{order.productId}</strong></div><div><span>Quantity</span><strong>{order.quantity}</strong></div><div><span>Unit price</span><strong>{order.price}</strong></div></div>
          <div className="activity"><h3>Observed activity</h3><ol>{timeline.map((item, i) => <li key={`${item.status}-${i}`}><span className="activity-dot" /><div><strong>{item.status === 'PROCESSED' ? 'Order processed' : 'Order pending'}</strong><p>{item.source === 'subscription' ? 'Received as a live update' : 'Current state when connected'}</p></div><time>{item.time}</time></li>)}</ol></div>
          <p className="footnote">Activity starts when you connect. An order may already be processed before its first snapshot.</p>
        </>}
      </section>
    </section>
    <footer><span>ORDER PLATFORM / DEVELOPER LAB</span><span>Live status. Clear visibility.</span></footer>
  </main>;
}
