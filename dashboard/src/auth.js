const FLOW_KEY = 'order-dashboard-pkce';
const SESSION_KEY = 'order-dashboard-session';
let callbackPromise;

export function base64url(bytes) {
  return btoa(String.fromCharCode(...new Uint8Array(bytes))).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}
function random() { return base64url(crypto.getRandomValues(new Uint8Array(48))); }
export function decodeClaims(token) {
  try {
    const part = token.split('.')[1].replaceAll('-', '+').replaceAll('_', '/');
    return JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(part.padEnd(Math.ceil(part.length / 4) * 4, '=')), c => c.charCodeAt(0))));
  } catch { throw new Error('The sign-in response was invalid. Please sign in again.'); }
}
export function sessionToken(config) {
  try {
    const saved = JSON.parse(sessionStorage.getItem(SESSION_KEY));
    const claims = decodeClaims(saved.idToken);
    if (!(claims.exp * 1000 > Date.now() + 5000) || claims.iss !== config.issuer || claims.aud !== config.clientId
        || claims.token_use !== 'id') throw new Error();
    return saved.idToken;
  } catch {
    sessionStorage.removeItem(SESSION_KEY);
    throw new Error('Your session has ended. Sign in to reconnect.');
  }
}

export async function signIn(config) {
  const verifier = random(), state = random(), nonce = random();
  const challenge = base64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  sessionStorage.setItem(FLOW_KEY, JSON.stringify({ verifier, state, nonce, createdAt: Date.now() }));
  const url = new URL('/oauth2/authorize', config.loginBaseUrl);
  url.search = new URLSearchParams({ client_id: config.clientId, response_type: 'code', redirect_uri: config.redirectUri,
    scope: 'openid email', state, nonce, code_challenge: challenge, code_challenge_method: 'S256' });
  window.location.assign(url.href);
}

export function completeSignIn(config) {
  // Share one token exchange even if a React effect is replayed in development.
  if (callbackPromise) return callbackPromise;
  const params = new URLSearchParams(window.location.search);
  if (!params.has('code') && !params.has('error')) return Promise.resolve(false);
  callbackPromise = (async () => {
    history.replaceState({}, '', config.redirectUri);
    const flowText = sessionStorage.getItem(FLOW_KEY);
    sessionStorage.removeItem(FLOW_KEY);
    let flow;
    try { flow = JSON.parse(flowText); } catch { /* Handle as a missing flow below. */ }
    if (params.has('error') || !flow || params.get('state') !== flow.state || !params.get('code')
        || Date.now() - flow.createdAt > 600000 || Date.now() < flow.createdAt) {
      throw new Error('Sign-in could not be verified. Start sign-in again.');
    }
    const response = await fetch(`${config.loginBaseUrl}/oauth2/token`, {
      method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'authorization_code', client_id: config.clientId,
        redirect_uri: config.redirectUri, code: params.get('code'), code_verifier: flow.verifier }),
    });
    if (!response.ok) throw new Error('Sign-in exchange failed. Please start sign-in again.');
    const tokens = await response.json();
    const claims = decodeClaims(tokens.id_token ?? '');
    if (claims.nonce !== flow.nonce || claims.iss !== config.issuer || claims.aud !== config.clientId
        || claims.token_use !== 'id' || !(claims.exp * 1000 > Date.now())) {
      throw new Error('Sign-in response could not be verified.');
    }
    // AppSync validates the JWT signature. Tokens never go into a config file or application logs.
    sessionStorage.setItem(SESSION_KEY, JSON.stringify({ idToken: tokens.id_token }));
    return true;
  })();
  return callbackPromise;
}

export function signOut(config) {
  sessionStorage.removeItem(SESSION_KEY); sessionStorage.removeItem(FLOW_KEY);
  const url = new URL('/logout', config.loginBaseUrl);
  url.search = new URLSearchParams({ client_id: config.clientId, logout_uri: config.redirectUri });
  window.location.assign(url.href);
}
