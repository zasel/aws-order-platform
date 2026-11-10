export function validateConfig(config, origin = window.location.origin) {
  if (config?.region !== 'us-east-1' || !/^us-east-1_[A-Za-z0-9]+$/.test(config.userPoolId ?? '')
      || !/^[a-z0-9]+$/.test(config.clientId ?? '')) throw new Error('Complete the dashboard configuration with stack outputs.');
  const graphql = new URL(config.graphqlUrl);
  const login = new URL(config.loginBaseUrl);
  const redirect = new URL(config.redirectUri);
  if (graphql.protocol !== 'https:' || !graphql.hostname.endsWith('.appsync-api.us-east-1.amazonaws.com')
      || graphql.pathname !== '/graphql' || graphql.search || graphql.hash || graphql.username || graphql.password
      || login.protocol !== 'https:' || !login.hostname.endsWith('.auth.us-east-1.amazoncognito.com')
      || login.pathname !== '/' || login.search || login.hash || login.username || login.password
      || redirect.origin !== origin || redirect.pathname !== '/' || redirect.search || redirect.hash
      || !(redirect.protocol === 'https:' || (redirect.protocol === 'http:' && redirect.hostname === 'localhost'))) {
    throw new Error('Use the exact AppSync, Cognito, and callback URLs from stack outputs.');
  }
  return { ...config, loginBaseUrl: login.origin, issuer: `https://cognito-idp.us-east-1.amazonaws.com/${config.userPoolId}` };
}

export async function loadConfig() {
  const response = await fetch('/config.local.json', { cache: 'no-store' });
  if (!response.ok) throw new Error('Add dashboard/public/config.local.json using the stack outputs. See README.');
  return validateConfig(await response.json());
}
