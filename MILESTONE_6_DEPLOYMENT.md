# Milestone 6 deployment and live verification

Latest verification (2026-11-09, successful fresh-order run): **all Milestone 6 end-to-end checks PASS**. Both tokens validated, authenticated queries matched DynamoDB, a fresh order persisted as PENDING then PROCESSED, its original event reached the authenticated subscription, and AppSync/SNS publishing succeeded. The React frontend remains undeployed as requested. Earlier authentication blockers and replay-only results below are historical; see the final successful verification section.

Executed the explicitly approved change set samcli-deploy1794255932 for aws-order-platform-dev on 2026-11-09 using profile order-platform, region us-east-1, account 839325698735. CloudFormation reached UPDATE_COMPLETE. Stack LastUpdatedTime: 2026-11-09T20:29:01.480000+00:00. No additional infrastructure changes were made.

## Deployed resources

All 15 additions listed in MILESTONE_6_CHANGE_SET.md were individually verified CREATE_COMPLETE with physical IDs. All seven Lambda functions are Active with LastUpdateStatus Successful. The dashboard EventBridge rule is enabled and targets only the publisher. The existing notification rule still targets the original SQS queue; its Lambda mapping is Enabled. SNS has zero subscriptions.

Public outputs:

- AppSync API ID: hd33nabtkzg2fltoo3ccbucjdm
- GraphQL: https://kafalb7mezhv7lg4paz4sikvqm.appsync-api.us-east-1.amazonaws.com/graphql
- Real-time: wss://kafalb7mezhv7lg4paz4sikvqm.appsync-realtime-api.us-east-1.amazonaws.com/graphql
- Dashboard client ID: 6dpk8u9p1dka6aj5ean5g93fnn
- User pool: us-east-1_YBriHvUsG
- Issuer: https://cognito-idp.us-east-1.amazonaws.com/us-east-1_YBriHvUsG
- Managed login: https://order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com
- Dashboard callback/logout: http://localhost:5173/
- Existing REST endpoint: https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com
- Existing Postman client ID: 1lb9id499flrnghgg28nfr9ktr

AppSync's deployed default authentication is Cognito, restricted to the dashboard client ID. Additional auth is AWS_IAM. The dashboard public client has code flow, openid/email scopes, no secret, and the expected callback/logout URLs. getOrder resolver exists and uses the Orders data source. Missing and invalid GraphQL tokens both returned HTTP 401.

## Live publishing and existing notification fan-out

The saved REST access token was expired; no dashboard-client ID token file was available. No fresh order was created. To verify the deployed publisher and existing fan-out independently of user authentication, tests used existing PROCESSED order 5e4fb540-bf4e-4ab9-937d-e9db6657b400. The order was read consistently and never modified.

1. Direct synchronous invocation of AppSyncPublisherFunction returned HTTP 200 with no FunctionError. The deployed Java publisher performs an IAM-signed mutation and verifies AppSync's returned orderId/status/eventId before reporting success.
2. A single labeled manual OrderProcessed replay was published to the existing bus. This is a verification event, not evidence of a new stream-driven status transition.
3. EventBridge event ID: 1ff23fe6-4744-6905-ef24-52f54b03f1f2.
4. Publisher structured log: operation appSyncUpdatePublished, same event ID and order ID.
5. Notification Lambda structured log: operation notificationPublished, same event ID and order ID, SNS message ID b23e8471-cdbb-5e13-b09e-e71dfd48b79d.
6. Before/after DynamoDB item comparison confirmed the existing order was identical.
7. Main SQS queue and notification DLQ each reported zero visible, in-flight and delayed messages after processing. Counts are approximate observations, not a guarantee of perpetual emptiness.
8. Recent logs for all seven Lambda functions showed zero structured ERROR/errorType entries, timeout/runtime error patterns, or StaticLoggerBinder warnings. Available Lambda Errors metric datapoints had sum zero; several functions had no datapoints because they were not invoked in this window. CloudWatch ingestion can lag, so this is a bounded observation.

The replay verifies EventBridge → publisher → AppSync IAM mutation and EventBridge → SQS → notification Lambda → SNS. It does not verify a fresh POST → DynamoDB Streams lifecycle or receipt by a GraphQL subscriber.

## Initial checks blocked (historical; superseded by latest verification below)

| Check | Status / reason |
| --- | --- |
| Cognito-authorized getOrder | Blocked: dashboard-client ID token missing |
| GraphQL order matches DynamoDB | Blocked: no authenticated GraphQL response; existing item was read directly only |
| Subscription start acknowledgement and received update | Blocked: dashboard-client ID token missing |
| Fresh POST returns 201/PENDING and GET reaches PROCESSED | Blocked: existing Postman access-token file expired |
| Hosted React browser experience | Not deployed as requested; no hosting resources created |

To resume, refresh .aws-sam/access-token.txt with an existing Postman-client access token carrying orders/write and orders/read. Obtain an ID token through Authorization Code + PKCE for DashboardAppClientId and save it privately in .aws-sam/dashboard-id-token.txt. Never paste or commit tokens. Browser queries/subscriptions require that dashboard ID token; the old Postman token is not interchangeable. The configured localhost callback requires a local callback handler or the locally run dashboard for completing login; production hosting is not required for direct GraphQL/WebSocket verification. Do not change callback infrastructure without approval.

Use the README's local dashboard instructions if needed; running locally is distinct from deploying frontend hosting. For deterministic subscriber testing, establish start_ack before triggering a publication. Fast real order processing can finish before the new order ID can be entered, so PENDING may appear only in the POST response while the first GraphQL snapshot is already PROCESSED. No artificial delay or processing change was introduced.

Local ignored evidence: .aws-sam/milestone6-deployment-verification.json and .aws-sam/milestone6-fanout-verification.json. These reports contain public resource IDs and test metadata, not passwords/tokens. A post-execution DescribeChangeSet lookup returned ChangeSetNotFound; successful stack events, UPDATE_COMPLETE, and created resources establish deployment completion. No further infrastructure action was taken in response.

No frontend deployment, SNS subscription, automatic Step Functions trigger/execution, user creation, password change, commit or push was performed. No token values were printed or logged.

## Earlier authenticated verification attempt (superseded)

Run completed 2026-11-09T21:05:59.484333+00:00, using profile order-platform in us-east-1. Stack remained UPDATE_COMPLETE. No infrastructure changes or frontend deployment were performed.

| Requested test | PASS/FAIL | Evidence / limitation |
| --- | --- | --- |
| 1. Verify both tokens locally | **FAIL overall** | Dashboard ID token PASS: RS256 signature verified against pool JWKS, issuer/client/type/expiry checked. REST access token FAIL: expired at 2026-11-09T20:57:32Z. Correct REST client and orders/read + orders/write scopes were present. |
| 2. Authenticated getOrder matches DynamoDB | **PASS** | Cognito-authorized query for existing order 5e4fb540-bf4e-4ab9-937d-e9db6657b400 matched a consistent DynamoDB GetItem for orderId, customerId, productId, quantity, price and status; price compared as Decimal. |
| 3. Authenticated GraphQL WebSocket subscription | **PASS** | Native GraphQL WebSocket accepted Cognito ID token and returned connection_ack and start_ack for the exact existing order ID. |
| 4. Create fresh order through POST /orders | **FAIL — blocked** | Expired REST token. Requested refresh and waited 90 seconds; no refreshed file arrived. No POST attempted with an expired credential and no new order created. |
| 5. Fresh order PENDING → PROCESSED | **FAIL — blocked** | Depends on test 4. An existing PROCESSED order is not evidence of a fresh transition. |
| 6. Connected subscription receives PROCESSED update | **PASS for existing-order replay; fresh-order case blocked** | Live authenticated subscription received the correct order ID, PROCESSED status, and matching event ID from one labeled EventBridge replay. No polling was used to receive this update. |
| 7. EventBridge → SQS → SNS still works | **PASS** | Correlated notificationPublished log acknowledged SNS publication for the replay event. |
| 8. Lambda errors and SQS DLQ | **PASS in observation window** | Zero error/timeout/runtime-error patterns or SLF4J warnings in recent logs for all seven functions. Main queue and DLQ had zero visible, in-flight, and delayed messages. |

The dashboard token was an ID token for client 6dpk8u9p1dka6aj5ean5g93fnn, valid until 2026-11-09T21:15:02Z. The expired access token was issued to REST/Postman client 1lb9id499flrnghgg28nfr9ktr. Token bytes, JWT payloads containing user identity, authorization headers, and credentials were not printed or stored in the reports.

Delivery evidence:

- Existing order: 5e4fb540-bf4e-4ab9-937d-e9db6657b400.
- Labeled test replay EventBridge event ID: ccb4039c-9827-7941-43a0-9aaf6cb3f653.
- Subscription received orderId above, status PROCESSED, eventId above.
- AppSyncPublisherFunction log: appSyncUpdatePublished with that event/order ID. This verifies the deployed IAM-signed mutation and connected Cognito subscription together.
- NotificationFunction log: notificationPublished with the same event/order ID and SNS message ID f4997c63-1ea6-51b2-9935-1f0f2975d28b.
- SNS subscription count remained zero.

CloudWatch Errors metrics had no datapoints yet in this short observation window; that is not evidence of a measured zero. The no-error result is supported by inspected invocation logs; metrics can lag. SQS counts are approximate snapshots.

The original stream worker was not invoked by the replay. Therefore this run verifies the live query and EventBridge/AppSync/SQS/SNS branches, **not the complete fresh-order REST → DynamoDB Streams lifecycle**. Refresh only the REST/Postman access token (orders/read and orders/write) to resume tests 4–5 and verify delivery for the new order. Refresh the dashboard ID token too if its stated expiry has passed. Neither token can substitute for the other. Server-generated order IDs also mean the exact fresh-order subscription can start only after POST returns; a sufficiently fast processor can publish before start_ack. Do not count a replay as proof of that original delivery.

Ignored local evidence: .aws-sam/m6-e2e-token-check.json, .aws-sam/m6-e2e-live-result.json, .aws-sam/m6-e2e-final-result.json. The WebSocket subscriptions were stopped after verification. No existing order writes, frontend deployment, infrastructure changes, SNS subscriptions, automatic Step Functions triggers, commits or pushes occurred.

## Final successful fresh-order end-to-end verification

Run began 2026-11-09T21:11:19.732Z. Primary log/queue/metric readback completed at 21:12:32.727407Z; subsequent read-only stream traversal confirmed both persisted status images. Account 839325698735, profile order-platform, region us-east-1, stack aws-order-platform-dev. **Milestone 6 implementation and requested backend/API end-to-end verification are complete.** Hosted React testing remains outside this approved scope; the frontend was not deployed.

| Check | Result | Evidence |
| --- | --- | --- |
| Both tokens | PASS | Both RS256 signatures verified against Cognito JWKS; expected issuer, token type, app client and expiry checked. REST token included orders/read and orders/write. |
| Cognito AppSync getOrder | PASS | Existing-order and fresh-order query results matched consistent DynamoDB reads, including decimal price and quantity. |
| WebSocket established before order creation | PASS | Authenticated connection_ack and an existing-order subscription start_ack received before POST. The server assigns the new ID, so its exact-order subscription was started and acknowledged immediately after the POST response. |
| Fresh authenticated POST | PASS | HTTP 201, orderId f6744b7a-70ea-4d63-8a9e-64c55bf8b793, status PENDING. |
| PENDING → PROCESSED persisted in DynamoDB | PASS | Stream NEW_IMAGE records show INSERT/PENDING followed by MODIFY/PROCESSED; REST GET returned HTTP 200/PROCESSED and GraphQL matched the stored item. |
| New order's subscription update | PASS | The live authenticated subscription received this new order's original PROCESSED event. No replay or manually published event was used in this run. |
| Worker → EventBridge → AppSync | PASS | orderEventPublished and appSyncUpdatePublished logs share the fresh order ID and event ID below. |
| EventBridge → SQS → notification Lambda → SNS | PASS | notificationPublished log has the same order/event ID and an acknowledged SNS message ID. |
| Lambda errors | PASS in observed window | No structured error, timeout/runtime error patterns, or SLF4J warnings in recent logs. Errors metrics had one datapoint each for CreateOrderFunction, GetOrderFunction, OrderProcessorFunction, AppSyncPublisherFunction and NotificationFunction; all sums were zero. Optional workflow functions had no datapoints because they were not invoked. |
| Main queue and DLQ | PASS | Both reported zero visible, in-flight, and delayed messages after processing. |

Correlation evidence:

- Fresh order ID: f6744b7a-70ea-4d63-8a9e-64c55bf8b793.
- Original EventBridge event ID: 59d0fc02-870c-512a-6b67-387123b06035.
- Subscription payload: same order/event IDs, status PROCESSED.
- SNS message ID: 6f1f4b94-9069-5925-b9ad-28f8a92f9055.
- DynamoDB INSERT/PENDING sequence: 5311200003314312217260678.
- DynamoDB MODIFY/PROCESSED sequence: 5311600003092612729419276.

The first shallow stream inspection ended on empty pages and did not capture the images; following stream iterators resolved the evidence gap. An independent bounded round-robin read across four active shards captured the same two records in 20 GetRecords calls. Both checks are read-only and do not consume/delete stream records. The final verification report records persistedPendingToProcessed=PASS.

The valid REST token used client 1lb9id499flrnghgg28nfr9ktr and expired at 21:25:58Z; the dashboard ID token used client 6dpk8u9p1dka6aj5ean5g93fnn and expired at 21:15:02Z. Both were valid during authenticated requests. Token bytes and credentials were never printed or copied into documentation.

This run observed the original delivery despite the documented server-generated-ID subscription timing race; it does not remove that architectural limitation or establish exactly-once delivery. REST GET was polled only by the verification harness to wait for processing; the received WebSocket event was not obtained by polling. Dashboard production code still uses subscription delivery plus snapshots on connection/reconnection. Queue counts and error metrics describe the observation window and may lag.

Final evidence files (ignored locally): .aws-sam/m6-e2e-final-result.json, .aws-sam/m6-e2e-live-result.json, .aws-sam/m6-e2e-token-check.json, .aws-sam/m6-e2e-stream-final.json. All eleven detailed checks in the final report are PASS. Stack remains UPDATE_COMPLETE; SNS subscription count remains zero. Subscriptions were stopped and the WebSocket closed after testing. Only the authorized fresh sample order was created; existing orders were not changed. No infrastructure changes, frontend deployment, SNS subscriptions, automatic workflow triggers/executions, commits or pushes occurred.
