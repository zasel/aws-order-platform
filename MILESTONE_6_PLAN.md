# Milestone 6: AppSync real-time dashboard

Implementation initially completed locally. The user subsequently authorized creation of an unexecuted change set; see [MILESTONE_6_CHANGE_SET.md](MILESTONE_6_CHANGE_SET.md). Execution, frontend deployment, SNS subscriptions, commits, and pushes remain unauthorized.

## Architecture

The existing POST → DynamoDB Streams → processor → EventBridge → SQS → notification Lambda → SNS path stays intact. An independent EventBridge rule fans out `com.example.orders` / `OrderProcessed` events to `AppSyncPublisherFunction`. It reads the complete order with a consistent DynamoDB GetItem and signs an AppSync mutation using its execution role (SigV4). It never writes an order. The NONE mutation resolver broadcasts the supplied order; it does not persist anything.

The React dashboard uses Cognito managed login, Authorization Code with PKCE S256, state and nonce. A separate public app client avoids changes to the existing Postman client or HTTP API audience. AppSync accepts that client's Cognito ID token for getOrder and subscriptions. Only IAM may call publishOrderUpdate. No API key, client secret, browser AWS credentials, or identity pool is used.

## Proposed resources

| Logical ID | Type | Action |
| --- | --- | --- |
| DashboardUserPoolClient | Cognito UserPoolClient | Add |
| DashboardManagedLoginBranding | Cognito ManagedLoginBranding | Add |
| OrderGraphqlApi | AppSync GraphQLApi | Add |
| OrderGraphqlSchema | AppSync GraphQLSchema | Add |
| AppSyncOrdersRole | IAM Role | Add |
| AppSyncOrdersDataSource | AppSync DataSource | Add |
| AppSyncNoneDataSource | AppSync DataSource | Add |
| AppSyncGetOrderResolver | AppSync Resolver | Add |
| AppSyncPublishResolver | AppSync Resolver | Add |
| AppSyncPublisherLogGroup | Logs LogGroup | Add |
| AppSyncPublisherRole | IAM Role | Add |
| AppSyncPublisherFunction | Lambda Function (SAM) | Add |
| OrderDashboardRule | Events Rule | Add |
| AppSyncPublisherPermission | Lambda Permission | Add |
| AppSyncPublisherInvokeConfig | Lambda EventInvokeConfig | Add |

No existing resource definitions are intentionally changed. The shared Maven artifact means a future SAM deployment can also update the Code of the six existing Lambdas even though their handlers and behavior are unchanged. No replacements or deletions are intended. This is a local proposal, not a CloudFormation change set; actual changes must be reviewed before execution.

New parameter: DashboardCallbackUrl (default http://localhost:5173/). New outputs: AppSyncGraphqlUrl, AppSyncApiId, DashboardAppClientId, DashboardCallbackUrl. Existing Cognito issuer/pool/domain outputs are reused.

## Permissions and logging

AppSync's data source role can only GetItem on Orders. The publisher can only GetItem on Orders, appsync:GraphQL on this API's Mutation/publishOrderUpdate field, and CreateLogStream/PutLogEvents within its own 14-day log group. EventBridge invocation is limited to the new rule/account. No table writes, SNS publish, SQS, Step Functions, or Cognito administration permissions are added. Structured publisher logs contain requestId, operation, orderId, eventId and errorType; they exclude JWTs, signed headers, order customer data, and upstream error bodies. AppSync field-level logging is disabled to avoid logging request payloads.

## Delivery and security limitations

- EventBridge and Lambda can deliver duplicates. The same eventId is republished on retries; the dashboard merges duplicates and never regresses PROCESSED to PENDING. There is no durable publication deduplication or exactly-once delivery.
- EventBridge target delivery retries last up to 24 hours/185 attempts. Lambda execution errors retry twice within one hour; exhausted events have no new dead-letter destination. Monitor appSyncUpdateFailed and Lambda errors. The existing notification DLQ is unchanged.
- Subscriptions have no durable replay. The browser waits for start_ack, then reads a consistent snapshot once; it reads again on reconnect. This closes the usual subscribe/query race without polling. An offline browser can miss intermediate transitions. Fast processing may mean the first visible state is already PROCESSED; no PENDING state is invented.
- The existing processor's DynamoDB update/EventBridge publication dual-write gap remains. This milestone does not change order processing or provide an outbox.
- The application currently has no per-customer ownership mapping: any authenticated dashboard-client user who knows an order ID can read/subscribe to it. Cognito authentication is not tenant isolation. Add owner claims and resolver authorization before using real customer data.
- Tokens are kept in sessionStorage, vulnerable to same-origin XSS; no token refresh is implemented. Sign in again after the 15-minute ID token expires. Use HTTPS and a restrictive hosting CSP for a production dashboard.
- Price is a GraphQL String to preserve decimal precision. Event time is delivery metadata, not a persisted order version. Status merging assumes the existing PENDING → PROCESSED lifecycle only.
- The dashboard is read-only. New orders are created with the existing Postman app client/access token and orders/write scope. No hosting resources or automatic workflow executions are introduced.

Live Cognito, AppSync resolver, IAM denial, and WebSocket integration tests require an approved future deployment. Local mocks do not prove deployed service integration.

## Local verification results

- Maven clean test: 101 tests, zero failures/errors/skips (includes all Milestones 1–5 regression tests).
- React/Vitest: 12 tests passed, covering UI, PKCE callbacks, protocol, reconciliation and schema boundaries.
- Vite production build: succeeded.
- SAM build: succeeded for all seven Java functions; built schema reference resolves to the local GraphQL file.
- SAM validate --lint: passed using current workspace SAM tooling, profile order-platform, region us-east-1.
- Local semantic template comparison: exactly the 15 additions listed above; zero existing resource-definition modifications or deletions. This comparison is against the pre-edit local template, not a live AWS drift assessment.
- git diff --check: passed (Windows line-ending notices only). No commit or push performed.

The host's global Node 16 was incompatible. Verification used an ignored workspace Node 22.23.4 installation and an explicit Node executable for Vite/Vitest. An initial missing Windows native compiler package was installed locally; npm audit reported zero vulnerabilities. Initial sandboxed Maven/SAM attempts failed on local access/profile visibility; the complete reruns passed outside the sandbox. Aws4Signer in the pinned SDK emits a deprecation compiler notice; requests use valid SigV4 signing, covered by tests.
