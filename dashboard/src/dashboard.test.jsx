import React from 'react';
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, act } from '@testing-library/react';
import { readFileSync } from 'node:fs';
import { parse } from 'graphql';
import { Dashboard } from './App.jsx';
import { mergeOrder, GET_ORDER, ON_ORDER_UPDATE, getOrder } from './graphql.js';
import { watchOrder } from './watch.js';
import { subscribeOrder } from './realtime.js';
import { validateConfig } from './config.js';
import { sessionToken } from './auth.js';

const pending = { orderId: 'one', customerId: 'customer', productId: 'product', quantity: 1, price: '12.50', status: 'PENDING' };
const processed = { ...pending, status: 'PROCESSED', eventId: 'event-one', updatedAt: '2026-11-09T12:00:00Z' };
const config = { graphqlUrl: 'https://example.appsync-api.us-east-1.amazonaws.com/graphql' };

describe('order reconciliation', () => {
  it('does not regress a live update with a stale snapshot and ignores duplicates', () => {
    expect(mergeOrder(processed, pending)).toBe(processed);
    expect(mergeOrder(processed, processed)).toBe(processed);
    expect(mergeOrder(processed, { ...processed, orderId: 'other' })).toBe(processed);
    expect(mergeOrder(pending, processed).status).toBe('PROCESSED');
  });
  it('subscribes before reading, recovers once per reconnect, and cancels cleanly', async () => {
    let handlers, resolve; const stop = vi.fn(), onOrder = vi.fn();
    const query = vi.fn(() => new Promise(r => { resolve = r; }));
    const cancel = watchOrder(config, 'one', { getToken: () => 'synthetic', onOrder, onError: vi.fn() }, {
      subscribe: (_, __, h) => { handlers = h; return stop; }, query,
    });
    expect(query).not.toHaveBeenCalled();
    const first = handlers.onReady(); handlers.onUpdate(processed); resolve(pending); await first;
    expect(onOrder).toHaveBeenCalledTimes(1); expect(onOrder.mock.calls[0][0].status).toBe('PROCESSED');
    const reconnect = handlers.onReady(); resolve(processed); await reconnect;
    expect(query).toHaveBeenCalledTimes(2); cancel(); expect(stop).toHaveBeenCalledOnce();
    handlers.onUpdate({ ...processed, eventId: 'later' }); expect(onOrder).toHaveBeenCalledTimes(1);
  });
  it('surfaces HTTP-200 GraphQL errors', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, json: async () => ({ errors: [{ message: 'private' }] }) })));
    await expect(getOrder(config, 'synthetic', 'one')).rejects.toThrow('rejected'); vi.unstubAllGlobals();
  });
});

describe('AppSync protocol', () => {
  it('waits for start_ack, filters operation IDs and stops subscriptions', () => {
    class Socket {
      static OPEN = 1; readyState = 1; sent = [];
      constructor(url, protocols) { this.url = url; this.protocols = protocols; Socket.last = this; }
      send(value) { this.sent.push(JSON.parse(value)); }
      close() { this.onclose?.(); }
      message(value) { this.onmessage({ data: JSON.stringify(value) }); }
    }
    const onReady = vi.fn(), onUpdate = vi.fn();
    const stop = subscribeOrder(config, 'one', { getToken: () => 'synthetic', onConnection: vi.fn(), onError: vi.fn(), onReady, onUpdate }, Socket);
    const ws = Socket.last; expect(ws.url).not.toContain('synthetic'); expect(ws.protocols[0]).toBe('graphql-ws');
    ws.onopen(); ws.message({ type: 'connection_ack' });
    expect(onReady).not.toHaveBeenCalled(); const id = ws.sent.find(x => x.type === 'start').id;
    ws.message({ type: 'start_ack', id }); ws.message({ type: 'start_ack', id }); expect(onReady).toHaveBeenCalledOnce();
    ws.message({ type: 'data', id: 'other', payload: { data: { onOrderUpdate: processed } } }); expect(onUpdate).not.toHaveBeenCalled();
    ws.message({ type: 'data', id, payload: { data: { onOrderUpdate: processed } } }); expect(onUpdate).toHaveBeenCalledWith(processed);
    stop(); expect(ws.sent.at(-1)).toEqual({ type: 'stop', id });
  });
});

describe('authentication and schema boundaries', () => {
  it('rejects expired and malformed browser sessions', () => {
    sessionStorage.setItem('order-dashboard-session', JSON.stringify({ idToken: 'invalid' }));
    expect(() => sessionToken({})).toThrow('session'); expect(sessionStorage.getItem('order-dashboard-session')).toBeNull();
  });
  it('rejects an untrusted endpoint', () => {
    expect(() => validateConfig({ region: 'us-east-1', userPoolId: 'us-east-1_Example', clientId: 'example', graphqlUrl: 'https://evil.example/graphql', loginBaseUrl: 'https://example.auth.us-east-1.amazoncognito.com', redirectUri: 'http://localhost:5173/' })).toThrow();
  });
  it('keeps browser reads Cognito-only and publishing IAM-only with full subscription fields', () => {
    const schema = parse(readFileSync('../appsync/schema.graphql', 'utf8'));
    const field = type => schema.definitions.find(x => x.name?.value === type).fields[0];
    expect(field('Mutation').directives.map(x => x.name.value)).toEqual(['aws_iam']);
    expect(field('Query').directives.map(x => x.name.value)).toEqual(['aws_cognito_user_pools']);
    expect(field('Subscription').directives.map(x => x.name.value)).toContain('aws_subscribe');
    expect(() => parse(GET_ORDER)).not.toThrow(); expect(() => parse(ON_ORDER_UPDATE)).not.toThrow();
  });
});

describe('dashboard', () => {
  it('requires sign-in before order lookup', () => {
    render(<Dashboard config={config} auth={{ sessionToken: () => { throw Error(); }, signIn: vi.fn() }} />);
    expect(screen.getByLabelText('Order ID')).toBeDisabled();
  });
  it('renders pending then processed from live callbacks without polling', () => {
    let handlers; const stop = vi.fn();
    const view = render(<Dashboard config={config} auth={{ sessionToken: () => 'synthetic' }} watch={(_, __, h) => { handlers = h; return stop; }} />);
    fireEvent.change(screen.getByLabelText('Order ID'), { target: { value: 'one' } });
    fireEvent.click(screen.getByRole('button', { name: /Watch order/ }));
    act(() => handlers.onOrder(pending, 'snapshot')); expect(screen.getByText('Pending')).toBeInTheDocument();
    act(() => handlers.onOrder(processed, 'subscription')); expect(screen.getByText('Processed')).toBeInTheDocument();
    expect(screen.getByText('Received as a live update')).toBeInTheDocument(); view.unmount(); expect(stop).toHaveBeenCalled();
  });
});
