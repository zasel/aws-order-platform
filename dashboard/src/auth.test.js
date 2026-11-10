import { beforeEach, afterEach, it, expect, vi } from 'vitest';
const config = { clientId: 'testclient', issuer: 'https://cognito-idp.us-east-1.amazonaws.com/us-east-1_Example',
  loginBaseUrl: 'https://example.auth.us-east-1.amazoncognito.com', redirectUri: 'http://localhost:5173/' };
beforeEach(() => { vi.resetModules(); sessionStorage.clear(); history.replaceState({}, '', '/?code=synthetic-code&state=state'); });
afterEach(() => { vi.unstubAllGlobals(); history.replaceState({}, '', '/'); });
function flow(state = 'state') {
  sessionStorage.setItem('order-dashboard-pkce', JSON.stringify({ verifier: 'synthetic-verifier', state, nonce: 'nonce', createdAt: Date.now() }));
}
function token(claims) { return `synthetic.${btoa(JSON.stringify(claims))}.synthetic`; }
it('rejects callback state mismatch before exchanging a code', async () => {
  flow('wrong'); const fetch = vi.fn(); vi.stubGlobal('fetch', fetch);
  const { completeSignIn } = await import('./auth.js');
  await expect(completeSignIn(config)).rejects.toThrow('verified'); expect(fetch).not.toHaveBeenCalled();
  expect(location.search).toBe(''); expect(sessionStorage.getItem('order-dashboard-pkce')).toBeNull();
});
it('exchanges a PKCE code once, verifies nonce, and stores only the ID token', async () => {
  flow(); const idToken = token({ iss: config.issuer, aud: config.clientId, nonce: 'nonce', token_use: 'id', exp: Date.now() / 1000 + 600 });
  const fetch = vi.fn(async () => ({ ok: true, json: async () => ({ id_token: idToken, access_token: 'discard-access', refresh_token: 'discard-refresh' }) }));
  vi.stubGlobal('fetch', fetch); const { completeSignIn, sessionToken } = await import('./auth.js');
  await Promise.all([completeSignIn(config), completeSignIn(config)]); expect(fetch).toHaveBeenCalledOnce();
  const body = fetch.mock.calls[0][1].body; expect(body.get('code_verifier')).toBe('synthetic-verifier'); expect(body.has('client_secret')).toBe(false);
  expect(sessionToken(config)).toBe(idToken); expect(sessionStorage.getItem('order-dashboard-session')).not.toContain('discard');
});
it('rejects a token with a different nonce', async () => {
  flow(); vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, json: async () => ({ id_token: token({ nonce: 'wrong' }) }) })));
  const { completeSignIn } = await import('./auth.js'); await expect(completeSignIn(config)).rejects.toThrow('verified');
  expect(sessionStorage.getItem('order-dashboard-session')).toBeNull();
});
