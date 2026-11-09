# Milestone 3 change set review

Created 2026-11-08 for account 839325698735 using profile order-platform, region us-east-1.

- Stack: aws-order-platform-dev
- Change set: samcli-deploy1794173739
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/samcli-deploy1794173739/cc7c9599-c9cd-40bf-bba5-f153b7333799
- Initially reviewed status: CREATE_COMPLETE / AVAILABLE.
- Executed after explicit approval on 2026-11-08. Stack reached UPDATE_COMPLETE.
- CognitoDomainPrefix parameter: order-platform-dev; planned domain prefix: order-platform-dev-839325698735.

## Scope verification before change-set creation

Verified both template.yaml and .aws-sam/build/template.yaml:

- OrdersResourceServer has Identifier orders and ScopeName read/write, defining orders/read and orders/write.
- OrdersUserPoolClient.AllowedOAuthScopes includes both custom scopes plus openid/email.
- App client depends on OrdersResourceServer, ensuring scope registration precedes client creation.
- OAuth is enabled, AllowedOAuthFlows is code only, and GenerateSecret is false.
- Callback is https://oauth.pstmn.io/v1/browser-callback.

The app client permits these scopes; Postman's authorization request must include the scopes as documented in README.md.

## Exact CloudFormation resource changes

| Action | Logical resource ID | Resource type | Details | Replacement |
| --- | --- | --- | --- | --- |
| Add | OrdersUserPool | AWS::Cognito::UserPool | Essentials email user pool | N/A |
| Add | OrdersResourceServer | AWS::Cognito::UserPoolResourceServer | Custom orders/read and orders/write scopes | N/A |
| Add | OrdersUserPoolClient | AWS::Cognito::UserPoolClient | Public authorization-code client, no secret | N/A |
| Add | OrdersUserPoolDomain | AWS::Cognito::UserPoolDomain | Managed login v2 domain | N/A |
| Add | OrdersManagedLoginBranding | AWS::Cognito::ManagedLoginBranding | Default app-client login branding | N/A |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api | Body: JWT authorizer, Cognito issuer/client references, POST orders/write and GET orders/read requirements | False |

Totals: 5 additions, 1 modification, 0 replacements, 0 deletions. The authorizer and route security are provisioned through the API OpenAPI Body update, so there is no separate authorizer logical resource in the change set. The existing API ID is gjvzitg9u2 and its endpoint is not replaced.

No changes are listed for any Lambda code/configuration, OrdersTable, DynamoDB Streams mapping, worker, IAM roles, existing log groups, or artifact stack. Existing identical Lambda artifacts were reused; SAM uploaded the new deployment template to the existing artifact bucket. New stack outputs expose the Cognito IDs, issuer/login/authorize/token URLs, callback, and scopes.

## Approval boundary

Executed only the approved change set. No additional infrastructure modifications or test-user creation were performed.

## Deployed configuration and verification

| Output | Value |
| --- | --- |
| CognitoUserPoolId | us-east-1_YBriHvUsG |
| CognitoAppClientId | 1lb9id499flrnghgg28nfr9ktr |
| CognitoIssuerUrl | https://cognito-idp.us-east-1.amazonaws.com/us-east-1_YBriHvUsG |
| CognitoLoginBaseUrl | https://order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com |
| CognitoAuthorizationEndpoint | https://order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com/oauth2/authorize |
| CognitoTokenEndpoint | https://order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com/oauth2/token |
| CognitoCallbackUrl | https://oauth.pstmn.io/v1/browser-callback |
| CognitoScopes | openid email orders/read orders/write |
| ApiUrl | https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com |

- Stack UPDATE_COMPLETE; deployment waiter exited successfully.
- POST /orders without a token: 401 Unauthorized.
- GET /orders/auth-negative-check without a token: 401 Unauthorized.
- Both routes with Bearer invalid.jwt.token: 401 Unauthorized.
- OIDC discovery and JWKS: 200; discovery issuer/authorize/token endpoints match outputs and signing keys are present.
- PKCE authorization request: 302 redirect to managed login; login page 200, with no error redirect. No signup/signin was submitted.
- Token endpoint rejected a deliberately invalid authorization code: 400 invalid_grant; no tokens were issued.
- Deployed client: OAuth enabled, code-only flow, no client secret, both custom scopes allowed, exact Postman browser callback.
- Resource server: identifier orders, scopes read and write verified directly. The older AWS CLI list-resource-servers paginator returned an invalid maxResults error; the direct describe-resource-server lookup succeeded. No configuration change was needed.
- Cognito domain ACTIVE; API routes both JWT-authorized, POST orders/write and GET orders/read.

Valid-user access-token issuance and authorized order processing remain untested for this milestone because no user was created or used. Follow the README Postman PKCE instructions with an existing test user, or obtain approval before creating one. No API orders were created by the negative checks.
