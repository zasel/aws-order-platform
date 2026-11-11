# AWS Real-Time Order Processing Platform — Milestone 10 architecture review

The [final architecture review](MILESTONE_10_ARCHITECTURE_REVIEW.md) includes Mermaid runtime/CI/CD diagrams, the AWS service inventory for Milestones 1–9, deployment-status distinctions, architectural risks and DVA-C02 coverage. Use the [exam gap study guide](MILESTONE_10_DVA_STUDY_GUIDE.md) for remaining study priorities and the [Milestone 9 record](MILESTONE_9_OBSERVABILITY_REVIEW.md) for completed CloudWatch/CloudTrail exercises. Phase 1 is deployed; Phase 2 remains local; active X-Ray tracing is not enabled. The temporary Milestone 9 alarm was deleted. Milestone 10 changes documentation only.

## Milestone 8: optional CI/CD and safe Lambda releases

Milestone 8 Phase 1 is **complete**. Application stack `aws-order-platform-dev` reached **UPDATE_COMPLETE** through pipeline execution `f220f2f0-64ff-4f4a-85b6-bc3d8ceb4206` (**SUCCEEDED**) on 2026-11-11 after separately authorized approvals of both manual gates. The support stack `aws-order-platform-dev-cicd` is UPDATE_COMPLETE, and all eight Lambda functions are Active / Successful. Cognito authentication, POST /orders, DynamoDB Streams processing, EventBridge → SQS → SNS, EventBridge → AppSyncPublisher, and S3 presigned upload (HTTP 200) **passed**. S3 download was **NOT TESTED (intentionally skipped)**; browser AppSync subscription delivery and SNS subscriber receipt were **NOT TESTED**. See [MILESTONE_8_PHASE_1_DEPLOYMENT.md](MILESTONE_8_PHASE_1_DEPLOYMENT.md) for the final verification record and historical deployment attempts.

**Milestone 8 Phase 2 — Lambda versions, aliases, and CodeDeploy canary deployments with automatic rollback** is implemented and validated **locally only**, for GetOrderFunction. Separate Bootstrap and Canary configurations preserve the other seven functions' deployed code; API Gateway GET uses the `live` alias after Bootstrap. Canary shifts 10% for five minutes then 100%, guarded by alias Errors/Throttles and API 5xx alarms. Phase 2 is **not deployed**. See [MILESTONE_8_PHASE_2_PLAN.md](MILESTONE_8_PHASE_2_PLAN.md) for IAM review, replacements, authenticated low-traffic health checks, validation results and separate approval boundaries. Successful samples do not guarantee canary defect detection.

The deployed source commit is `0453a680213de14ef781b5ad53dcd9fac9cc92aa`. The reviewed Change Set contained 13 modifications, zero additions/deletions/definite replacements, and one conditional Lambda permission replacement. Push detection remains disabled; no alias bootstrap or CodeDeploy enablement was performed. [MILESTONE_8_PLAN.md](MILESTONE_8_PLAN.md) contains the original architecture, IAM, setup prerequisites, rollback runbook, optional resource changes, costs and DVA-C02 takeaways; the Phase 1 records describe the deployed state. The generic templates below remain future-phase designs.

[buildspec.yml](buildspec.yml) uses Java 17, Maven tests, Python release-safety tests, SAM lint/build/package and an explicit four-file release artifact. [cicd/pipeline.yaml](cicd/pipeline.yaml) defaults to disabled, consumes an existing approved GitHub CodeConnections ARN, disables push detection and has two manual gates: authorize change-set creation, then approve execution of the exact changes. [cicd/deployment-role.yaml](cicd/deployment-role.yaml) supplies a separate opt-in code-only CloudFormation role and a mandatory boundary for its narrow CodeDeploy role. Do not provision either template or authorize a connection until approved.

The read-only GET /orders/{orderId} function demonstrates versions/alias strategies through generated templates. None is the default and changes nothing. Bootstrap establishes the live alias in a first approved release; later AllAtOnce, Canary10Percent5Minutes or Linear10PercentEvery1Minute releases use CodeDeploy. Alarm rollback covers Lambda errors/throttles and API 5xx (including HTTP 500 returned without a Lambda exception). No automatic test traffic or deployment hooks are created. The first alias adoption changes the API integration and recreates its invocation permission; the Lambda function and API themselves are not replaced.

Local-only validation examples from the project root:

```powershell
mvn clean test
.\.aws-sam\tooling\Scripts\python.exe -m unittest discover -s ci/tests -p 'test_*.py'
.\.aws-sam\tooling\Scripts\python.exe -m ci.render_template --strategy Canary10Percent5Minutes --output .aws-sam/m8-Canary10Percent5Minutes.yaml
.\.aws-sam\tooling\Scripts\python.exe -m ci.review_strategies
sam validate --lint --template-file cicd/pipeline.yaml --profile order-platform --region us-east-1
sam validate --lint --template-file cicd/deployment-role.yaml --profile order-platform --region us-east-1
sam validate --lint --template-file .aws-sam/m8-Canary10Percent5Minutes.yaml --profile order-platform --region us-east-1
sam build --template-file .aws-sam/m8-Canary10Percent5Minutes.yaml --build-dir .aws-sam/m8-build --profile order-platform --region us-east-1
```

Use the current workspace SAM CLI (`.\.aws-sam\tooling\Scripts\python.exe -m samcli`) if the global SAM version is older. Rendering and reviewing templates does not create aliases or change sets. **Do not run ci.prepare_release or the cloud buildspec locally expecting an offline build**: preparation reads the deployed stack, and sam package/finalize --upload-rollback-bundle upload artifacts in an approved cloud build. Current local checks do not upload anything.

CloudFormation rollback restores stack resource/code properties when an update fails; CodeDeploy rollback restores traffic on the versioned alias during its deployment. Neither reverses DynamoDB writes, events, SNS deliveries or uploaded files. Keep compatible data contracts and an approved known-good version/template bundle. Missing traffic is not proof that a canary is healthy, and an alarm after a completed deployment does not trigger an automatic rollback here.

Local results: **125 Maven tests and 12 Python tests passed; generated canary SAM build succeeded; application, CI/CD and strategy templates passed SAM lint validation.** The subsequently approved Phase 1 source publication and nine-resource support deployment are recorded above. The generic future-phase role/alias/CodeDeploy templates remain unprovisioned. Any retry, manual pipeline start, application change-set approval or further cloud change requires explicit authorization.

## Milestone 7: private encrypted order attachments

Milestone 7 backend is **deployed: UPDATE_COMPLETE**. It adds S3 presigned upload/download endpoints, a customer-managed KMS key, and a generated Secrets Manager key used to sign user-bound attachment references. All ten resumed verification checks passed, including encrypted versioned upload/download, content integrity, unauthorized 401 responses, REST endpoints, logs and AppSync infrastructure. An optional authenticated AppSync query is separately blocked by an expired dashboard token; backend IAM publication passed. See [MILESTONE_7_DEPLOYMENT.md](MILESTONE_7_DEPLOYMENT.md) for results, [MILESTONE_7_CHANGE_SET.md](MILESTONE_7_CHANGE_SET.md) for approved changes, and [MILESTONE_7_PLAN.md](MILESTONE_7_PLAN.md) for IAM/security limits.

After a separately approved future deployment, use the existing **REST/Postman client access token** with orders/write and orders/read. Dashboard ID tokens cannot authorize these REST routes. The URL endpoints return HTTP 200; actual object bytes travel directly between your HTTP client and S3. No AWS credentials are needed by the uploading/downloading client.

Example PowerShell verification against the deployed routes, using a fresh REST token:

```powershell
# Keep tokens, references, and URLs in memory; do not print these variables or enable tracing.
$restToken = (Get-Content .aws-sam/access-token.txt -Raw).Trim()
$apiUrl = '<ApiUrl stack output>'
$orderId = '<existing order UUID>'
$file = (Resolve-Path .\sample.txt).Path
$bytes = [IO.File]::ReadAllBytes($file)
$sha = [Security.Cryptography.SHA256]::Create()
try { $checksum = [Convert]::ToBase64String($sha.ComputeHash($bytes)) }
finally { $sha.Dispose() }
$auth = @{ Authorization = "Bearer $restToken" }
$body = @{ contentType = 'text/plain'; sizeBytes = $bytes.Length; checksumSHA256 = $checksum } | ConvertTo-Json
$upload = Invoke-RestMethod -Method Post -Uri "$apiUrl/orders/$orderId/attachments/upload-url" -Headers $auth -ContentType 'application/json' -Body $body
$headers = @{}
foreach ($property in $upload.link.headers.PSObject.Properties) {
  # The HTTP client supplies Host/Content-Length; Content-Type is passed explicitly below.
  if ($property.Name -notin @('host', 'content-length', 'content-type')) { $headers[$property.Name] = [string]$property.Value[0] }
}
$null = Invoke-WebRequest -UseBasicParsing -Method Put -Uri $upload.link.url -Headers $headers -ContentType 'text/plain' -InFile $file
$request = @{ attachmentToken = $upload.attachmentToken } | ConvertTo-Json
$download = Invoke-RestMethod -Method Post -Uri "$apiUrl/orders/$orderId/attachments/download-url" -Headers $auth -ContentType 'application/json' -Body $request
$null = Invoke-WebRequest -UseBasicParsing -Uri $download.link.url -OutFile .\downloaded-sample.txt
# Compare hashes without displaying signed URLs or references.
(Get-FileHash $file).Hash -eq (Get-FileHash .\downloaded-sample.txt).Hash
```

Required negative tests after approval: missing token → 401; missing scope → 403; invalid body/checksum/size or altered/cross-user/expired reference → 400; unknown order → 404; reused conditional PUT → 412; unsigned HTTP or wrong/missing SSE-KMS headers/key → denied; expired/tampered URL → denied. Verify GetSecretValue and KMS decryption work only for the intended secret/bucket prefix and that existing order/subscription/notification behavior remains intact. Never fetch the secret value merely to inspect it in a terminal.

The bucket has **versioning enabled**. Current objects expire after **seven days**; noncurrent versions expire seven days after becoming noncurrent, and expired delete markers are cleaned up. Bytes can remain longer than seven days because version expiration and lifecycle processing are separate. Attachment references expire after **24 hours** and each S3 URL after **five minutes**. Bucket, bucket policy, KMS key and secret are retained on stack deletion, so they need an approved cleanup plan and can continue to incur charges. MIME checks are not malware scanning. Existing orders lack owner claims; the new routes isolate attachment access by Cognito subject but do not add order ownership. Use sample data. No dashboard attachment UI or browser S3 CORS is added.

Local checks: `mvn clean test`, `sam build --profile order-platform --region us-east-1`, and `sam validate --lint --profile order-platform --region us-east-1`. Use the current workspace SAM tooling if the global version is older. The Milestone 7 plan records the full commands and results.

## Milestone 6: local AppSync dashboard implementation

Milestone 6 backend is deployed; the approved change set reached **UPDATE_COMPLETE**. The React frontend remains undeployed. See [MILESTONE_6_DEPLOYMENT.md](MILESTONE_6_DEPLOYMENT.md) for live verification and authentication blockers, [MILESTONE_6_CHANGE_SET.md](MILESTONE_6_CHANGE_SET.md) for the approved changes, and [MILESTONE_6_PLAN.md](MILESTONE_6_PLAN.md) for IAM and delivery limitations.

```mermaid
flowchart LR
  Orders[(Existing Orders)] --> Streams[Existing DynamoDB Streams worker]
  Streams --> Bus[Existing EventBridge bus]
  Bus --> Queue[Existing SQS → notification Lambda → SNS]
  Bus --> Publisher[New AppSync publisher Lambda]
  Publisher -. consistent GetItem .-> Orders
  Publisher -->|IAM signed mutation| AppSync[New AppSync API]
  Cognito[Existing Cognito pool / new dashboard client] --> Browser[React dashboard]
  Browser -->|Cognito query and subscription| AppSync
  AppSync -. GetItem only .-> Orders
```

The existing order lifecycle, notification pipeline, Postman client, HTTP API authorizer, and manual Step Functions workflow remain unchanged. The new GraphQL API exposes getOrder, an IAM-only publishOrderUpdate mutation, and a Cognito-only onOrderUpdate subscription filtered by orderId. Browser users cannot publish updates. The Order type allows both authentication modes so backend mutation results can reach browser subscribers. Unit price is a String to preserve decimal precision.

### Run the React dashboard after an approved deployment

Use Node.js **22.22.2 or newer in the Node 22 line** (or a supported newer LTS), npm, Java 17, Maven, and a current SAM CLI. The globally installed Node 16 and older SAM versions are insufficient. No hosting resources are created. These commands run locally:

```powershell
Set-Location C:\Projects\aws-order-platform\dashboard
npm ci
Copy-Item public/config.example.json public/config.local.json
# Fill in the public configuration values described below.
npm test
npm run build
npm run dev
```

The development URL must be exactly http://localhost:5173/, including the trailing slash. DashboardCallbackUrl registers that URL for callback and logout; change it to your HTTPS root URL for future hosting. Use the same hostname throughout; 127.0.0.1 is a different origin. No current stack outputs include the new resources until deployment is approved.

Set public/config.local.json from the future stack outputs:

| Configuration | Stack output/value |
| --- | --- |
| region | us-east-1 |
| userPoolId | CognitoUserPoolId |
| clientId | **DashboardAppClientId**, not the Postman client |
| loginBaseUrl | CognitoLoginBaseUrl |
| graphqlUrl | AppSyncGraphqlUrl |
| redirectUri | DashboardCallbackUrl |

These identifiers and endpoints are public configuration. Do not add tokens, credentials, passwords, or client secrets. The local file, node_modules, dist, and test coverage are ignored by Git. The build copies the local public configuration if present; review it before sharing a build.

Choose Sign in securely and use an existing Cognito account. The public client uses Authorization Code + PKCE S256, verifies state and nonce, and stores only the ID token in sessionStorage. AppSync verifies the JWT signature, pool and client. The dashboard requests openid/email and uses the **ID token**; existing REST/Postman testing continues to use its separate client, **access token**, and orders/read or orders/write scopes. There is no browser client secret, API key, or AWS credential. Sign in again when the 15-minute session expires; refresh tokens are deliberately discarded.

### Verification

Run the existing Java checks from the project root:

```powershell
mvn clean test
sam build --profile order-platform --region us-east-1
sam validate --lint --profile order-platform --region us-east-1
```

After a separately approved deployment, sign in and select Watch order with a known order ID. The dashboard establishes a subscription and waits for start_ack before fetching one consistent snapshot. Processing updates arrive through WebSocket, without polling. Create sample orders using the existing authenticated Postman POST /orders flow and paste the returned ID. If processing wins the race, the first displayed status is already PROCESSED; observing PENDING is timing dependent. The dashboard never delays the worker or fabricates a transition. Developer Tools should show one snapshot per subscription/reconnection and subscription frames for live updates, not repeated timed queries.

Verify missing/invalid tokens reject queries/subscriptions; a Cognito token must also be rejected for publishOrderUpdate. Verify publisher logs contain appSyncUpdatePublished for the order/event ID, and confirm existing SQS/SNS processing still succeeds. These are future live checks, not claims of local end-to-end verification. Existing notification queues, DLQ and SNS subscriptions are untouched.

The browser merges duplicate event IDs, rejects status regression, and takes a new snapshot on reconnect. Subscriptions have no replay, exhausted publisher retries have no new DLQ, and the existing processor's database/event dual-write gap remains. Fast transitions or offline periods can skip visible intermediate states. Authentication currently permits any dashboard-client user to read a known order ID: there is no per-customer ownership enforcement. Use sample data only. See the plan for full tradeoffs and IAM details. Local tests cover publisher signing/failures, schema authorization boundaries, subscription acknowledgments, stale snapshots, duplicates, PKCE callback validation, and dashboard rendering.

Postman → Cognito managed login (Authorization Code + PKCE) → API Gateway HTTP API JWT authorizer → Java 17 Lambda → DynamoDB Orders → DynamoDB Streams → OrderProcessorFunction → DynamoDB status update → EventBridge custom bus/rule → SQS standard queue → NotificationFunction → SNS topic.

Failed SQS consumer messages are retried and redriven to a separate SQS dead-letter queue. Milestone 4 is deployed and authenticated end-to-end verification passed: POST 201/PENDING, GET 200/PROCESSED, correlated SNS publication log, and empty main/DLQ queues after processing. See MILESTONE_4_CHANGE_SET.md for evidence. No SNS subscriptions are defined or created.

POST /orders invokes CreateOrderHandler, validates the request, assigns a UUID and PENDING status, and conditionally writes the item. GET /orders/{orderId} invokes GetOrderHandler and uses a strongly consistent GetItem so a newly created order is immediately readable. The handlers use plain Java 17 without Spring Boot; the optional Step Functions workflow described below is separate from the stream-driven API lifecycle.

Milestone 3 is deployed and requires Cognito access tokens on both API routes. Missing and invalid tokens were verified to return 401; valid-user access was verified during the Milestone 4 test. See MILESTONE_3_CHANGE_SET.md for Cognito outputs and MILESTONE_4_CHANGE_SET.md for authenticated verification. POST creates a new order on every request; there is no client idempotency key yet. Use sample data. All infrastructure, including Cognito, log groups, and the deployment artifact bucket, is declared in SAM templates.

## Milestone documentation

| Milestone | Review and deployment evidence |
| --- | --- |
| 1: API, Lambda, DynamoDB | [Historical change-set summary](MILESTONE_1_CHANGE_SET.md), [original deployment/logging record](DEPLOYMENT_PLAN.md) |
| 2: DynamoDB Streams | [Change set and verification](MILESTONE_2_CHANGE_SET.md) |
| 3: Cognito | [Change set and verification](MILESTONE_3_CHANGE_SET.md), [implementation plan](MILESTONE_3_PLAN.md) |
| 4: EventBridge, SQS, SNS | [Change set and end-to-end verification](MILESTONE_4_CHANGE_SET.md), [implementation plan](MILESTONE_4_PLAN.md) |
| 5: Step Functions | [Change set](MILESTONE_5_CHANGE_SET.md), [deployment and execution results](MILESTONE_5_DEPLOYMENT.md), [implementation plan](MILESTONE_5_PLAN.md) |
| 6: AppSync dashboard | [Deployment and live verification](MILESTONE_6_DEPLOYMENT.md), [implementation plan](MILESTONE_6_PLAN.md) |
| 7: Encrypted attachments | [Deployment and verification](MILESTONE_7_DEPLOYMENT.md), [implementation plan](MILESTONE_7_PLAN.md) |
| 8: CI/CD | [Phase 1 deployment](MILESTONE_8_PHASE_1_DEPLOYMENT.md), [Phase 2 local implementation](MILESTONE_8_PHASE_2_PLAN.md) |
| 9: Observability | [CloudWatch, X-Ray readiness and CloudTrail exercise record](MILESTONE_9_OBSERVABILITY_REVIEW.md) |
| 10: Final review | [Architecture and diagrams](MILESTONE_10_ARCHITECTURE_REVIEW.md), [DVA-C02 gap study guide](MILESTONE_10_DVA_STUDY_GUIDE.md) |

Plans include historical pre-deployment assumptions. Use the deployment/verification records for completed outcomes. Account IDs, resource ARNs, Cognito app client IDs for this public client, and API/login URLs in these documents are identifiers rather than passwords or client secrets. Keep bearer tokens, credentials, private keys, and environment files out of Git even when they are expired. Build/tooling directories and common secret filenames are excluded by .gitignore; forced staging can bypass those rules, so review staged files before any approved commit.

## Step Functions simulation workflow (Milestone 5)

Milestone 5 is deployed and five deterministic manual scenarios passed: approval, decline, transient recovery, retry exhaustion, and permanent failure. See MILESTONE_5_DEPLOYMENT.md for exact execution ARNs, histories/log verification, unchanged-order checks, and the read-only scope of pipeline health verification. Future deployments and workflow executions still require approval.

Milestone 5 adds an **opt-in AWS Step Functions Standard workflow** for an existing order. It is started explicitly with IAM-authorized StartExecution using the workflow ARN output; it has no API, EventBridge, schedule, or stream trigger. Validation reads the same Orders table with a strongly consistent GetItem, then the workflow simulates payment. Neither task writes an order, publishes an event, sends a notification, or calls a payment provider. No real provider, card data, financial ledger, or charges are involved.

```mermaid
flowchart LR
  API[Authenticated POST /orders] --> Orders[(Orders table)]
  Orders --> Streams[DynamoDB Streams]
  Streams --> Worker[Existing OrderProcessor]
  Worker --> Events[EventBridge]
  Events --> Queue[SQS]
  Queue --> Notify[Notification Lambda]
  Notify --> Topic[SNS topic]
  CLI[Explicit StartExecution] --> Workflow[Standard workflow]
  Workflow --> Validate[Order validation Lambda]
  Validate -. GetItem only .-> Orders
  Workflow --> Payment[Simulated payment Lambda]
```

The definition is [statemachine/order-workflow.asl.json](statemachine/order-workflow.asl.json). ValidateOrder is a Task that checks orderId, stored customer/product identifiers, positive quantity/price, and PENDING or PROCESSED status. It computes the simulated amount from stored price × quantity, never from a client-supplied price. IsOrderValid is a Choice; invalid/missing orders terminate at InvalidOrder (Fail) without payment. SimulatePayment is a Task; IsPaymentApproved chooses WorkflowSucceeded (Succeed) or PaymentDeclined (Fail). Both Tasks use bounded exponential Retry and Catch. Validation task failures terminate at ValidationFailed; payment task failures terminate at PaymentFailed.

### Workflow input and simulation behavior

Supply a JSON **object** containing an existing orderId. paymentMode defaults to APPROVE. transientFailures defaults to two for TRANSIENT and accepts integers 0–10. Invalid options fail validation. Payment modes are case-sensitive.

```json
{"orderId":"<existing-order-id>","paymentMode":"TRANSIENT","transientFailures":2}
```

| Scenario | Expected execution status | Terminal state/error | Payment task calls |
| --- | --- | --- | --- |
| APPROVE | SUCCEEDED | WorkflowSucceeded | 1 |
| DECLINE | FAILED | PaymentDeclined | 1, no payment retries |
| TRANSIENT, transientFailures=2 | SUCCEEDED | WorkflowSucceeded | 3: two simulated failures, then approval |
| TRANSIENT, transientFailures=4 | FAILED | PaymentProcessingFailed (PaymentFailed state) | 4: initial attempt plus three retries |
| FAIL | FAILED | PaymentProcessingFailed (PaymentFailed state) | 1, permanent simulation error caught immediately |
| Unknown/malformed order or invalid options | FAILED | InvalidOrder | 0 |

TransientPaymentException is retried up to three times with 1/2/4-second backoff. The workflow passes `$$.State.RetryCount`, starting at zero, to the simulation; caller-supplied retryCount is ignored. No per-container counters or sleeping Lambda are used. Validation storage failures use OrderValidationUnavailableException and two retries (three total calls). Lambda service/throttling/timeout errors are also retryable. Task timeout is 20 seconds, Lambda timeout is 15 seconds, and workflow timeout is 180 seconds. Expected declines and exhausted/permanent failures intentionally make the execution FAILED; this is a learning example's business-result convention, not a charge or infrastructure failure.

### Idempotency and architecture tradeoffs

- Standard StartExecution with the same execution name and **identical input bytes** returns the existing running execution; a closed execution or different input with that name returns ExecutionAlreadyExists. Names are reserved for 90 days. Use stable per-order/scenario names and keep the same JSON file for retries; do not generate random execution names to work around duplicate-start errors. See [AWS StartExecution semantics](https://docs.aws.amazon.com/step-functions/latest/apireference/API_StartExecution.html).
- Payment simulation is pure and deterministic: the same orderId, mode, and normalized stored amount produce the same simulationId and result after the transient threshold, independent of Lambda instance or retry count. It has no side effects beyond logging. This is not a durable payment ledger or a guarantee of exactly-once external effects; redriving resets Step Functions retry counts, so transient simulations may repeat their initial failures. A future real provider would require persistent idempotency keys/records and its own reconciliation strategy.
- **The stream worker remains the sole owner of PENDING → PROCESSED and OrderProcessed publication.** It may process the order before this workflow starts. This workflow accepts either PENDING or PROCESSED, never races to update status, never suppresses SNS, and never emits duplicate OrderProcessed events. A simulated payment decline does not roll back PROCESSED or cancel notifications. Payment is deliberately not a fulfillment gate in this milestone. Making it a gate requires redesigning who owns the lifecycle and the Milestone 4 dual-write/outbox problem; simply running a second writer alongside the stream worker would be unsafe.
- Validation reads a snapshot; an out-of-band change to an order between task retries can change the snapshot. Existing API fields are immutable through the current routes, but this lab does not lock or version financial data. There is no starter Lambda, automatic integration, per-customer ownership authorization, or real payment SDK. Cognito still protects POST/GET; starting executions uses AWS IAM, not the Cognito access token.

### IAM and logging

ValidationRole grants only GetItem on Orders plus writes to its own pre-created log group. PaymentRole grants only writes to its own log group; it has no data-plane permissions. OrderWorkflowRole can InvokeFunction only on the two workflow Lambda ARNs. Its trust policy limits states.amazonaws.com to this account and this state machine ARN. Workflow log writes are scoped to its log group; the eight CloudWatch Logs delivery/describe/resource-policy APIs use Resource `*` because they do not support log-group resource scoping. No wildcard Lambda invocation or table-write permission is granted. See [AWS workflow logging permissions](https://docs.aws.amazon.com/step-functions/latest/dg/cw-logs.html).

The two Lambda tasks use structured JSON logs with requestId, operation, orderId when validated, simulationId/outcome/retryCount when available, and errorType on failure; they do not dump input, customer/product fields, amounts, or exception text. All three new log groups retain logs for 14 days. Workflow CloudWatch logging is ERROR with IncludeExecutionData=false; successful execution history remains in Step Functions. Failed scenarios and intermediate retries can produce expected error logs. Standard execution history can still contain full input/output, so never include tokens, passwords, card data, or unnecessary customer data in execution input.

### Testing after a separately approved deployment

Do not run these AWS execution commands during local implementation. After approval, deployment, and resource verification, reuse an existing orderId from authenticated POST/GET. The original pipeline can process and notify normally; workflow scenarios must leave its final order status and notification behavior unchanged. No new SNS subscription is required.

Read the ARN, write each input file, then start a scenario with a stable name (this creates billable workflow executions only after approval):

```powershell
$workflowArn = aws cloudformation describe-stacks --stack-name aws-order-platform-dev --profile order-platform --region us-east-1 --query "Stacks[0].Outputs[?OutputKey=='OrderWorkflowArn'].OutputValue | [0]" --output text
$orderId = '<existing-order-id>'
foreach ($mode in @('APPROVE', 'DECLINE', 'TRANSIENT', 'FAIL')) {
    $inputFile = ".aws-sam/workflow-$mode.json"
    @{orderId=$orderId; paymentMode=$mode} | ConvertTo-Json -Compress | Set-Content -Encoding ascii $inputFile
    $executionName = "m5-$orderId-$($mode.ToLowerInvariant())"
    aws stepfunctions start-execution --state-machine-arn $workflowArn --name $executionName --input "file://$inputFile" --profile order-platform --region us-east-1
}
```

For retry exhaustion, create a separate input/name instead of changing an existing execution's input:

```powershell
@{orderId=$orderId; paymentMode='TRANSIENT'; transientFailures=4} | ConvertTo-Json -Compress | Set-Content -Encoding ascii .aws-sam/workflow-exhausted.json
aws stepfunctions start-execution --state-machine-arn $workflowArn --name "m5-$orderId-exhausted" --input file://.aws-sam/workflow-exhausted.json --profile order-platform --region us-east-1
aws stepfunctions describe-execution --execution-arn <returned-execution-arn> --profile order-platform --region us-east-1
aws stepfunctions get-execution-history --execution-arn <returned-execution-arn> --profile order-platform --region us-east-1
```

Wait for each execution to reach its expected terminal status. Inspect history to see Task/Choice/Retry/Catch paths; for a successful TRANSIENT execution expect two failed payment attempts then approval. Compare simulationId on repeated identical handler results; retrying StartExecution while running should return the same execution. A duplicate start after completion should return ExecutionAlreadyExists, not launch another run. Inspect validation/payment log groups and OrderWorkflowLogGroupName, then GET the existing order with the Cognito token to confirm the original lifecycle is unaffected. Operators need StartExecution on this state machine and DescribeExecution/GetExecutionHistory on its executions; those permissions are not added to existing Lambda roles.

Local tests execute the real ASL graph through a small interpreter for the Task/Choice/Retry/Catch/Succeed/Fail subset used here, with actual handlers and mocked storage. They use virtual backoff and check terminal states, call counts, caught error names, no payment on invalid orders, and use of retry context rather than caller input. Template tests check Standard type, task bindings, scoped IAM, and absence of automatic triggers. This is not a full AWS runtime/IAM/timeout emulator; live history and integration validation remain pending an approved deployment.

## Asynchronous notifications (Milestone 4)

OrderProcessorFunction still consumes only INSERT records with a PENDING new image and atomically updates the order to PROCESSED with its existing condition. Only the invocation that succeeds at this update calls PutEvents on the custom bus. The event has source `com.example.orders`, detail-type `OrderProcessed`, and JSON detail `{"orderId":"...","status":"PROCESSED"}`. The worker checks both HTTP/SDK errors and PutEvents per-entry failures, including missing acknowledgements. Duplicate records whose conditional update fails are acknowledged without publishing an event. The EventBridge rule matches source and detail-type and sends the full event envelope to the notification queue.

NotificationFunction validates the envelope's source, detail-type, id, orderId, and PROCESSED status. It publishes a JSON SNS message containing eventId, eventType, orderId, and status. A successful SNS Publish message ID is required before acknowledging the SQS record. The SNS topic has **no subscriptions**: successful publication does not deliver email or preserve a readable inbox. No email subscription is created by the template, implementation, or verification instructions.

The standard SQS queue has a 180-second visibility timeout, four-day retention, managed server-side encryption, and maxReceiveCount=3. Its DLQ has 14-day retention and accepts redrive only from this queue. NotificationFunction runs with a 30-second timeout, batch size five, zero batch window, and ReportBatchItemFailures. This gives at least six times the function timeout for visibility, as [AWS recommends](https://docs.aws.amazon.com/lambda/latest/dg/services-sqs-configure.html). Only failed SQS message IDs are returned; invalid messages are retried and eventually redriven rather than discarded or published. SQS retries occur after visibility expiry; redrive timing/counts are approximate. SNS calls are bounded to four seconds total per call (two seconds per attempt); EventBridge calls are bounded to five seconds total.

Delivery limitations:

- **Dual-write gap:** DynamoDB UpdateItem and EventBridge PutEvents are not atomic. If the process crashes, loses its update response, or cannot publish after the update commits, the order stays PROCESSED but a notification can be lost. The stream invocation reports a failure when publication fails, but its replay fails the PENDING condition and intentionally does not republish. The worker emits `orderEventPublishFailed` for known post-update publish failures. Automatic gap recovery would require a separate outbox/recovery design; this milestone does not claim guaranteed notification delivery.
- SDK retries, EventBridge, standard SQS, and SNS are not an exactly-once pipeline. A duplicate stream delivery failing the condition causes no extra PutEvents call, but acknowledgement loss or downstream redelivery can still duplicate notifications. Repeated SQS messages are published with the same eventId for downstream deduplication. No persistent notification deduplication store is added.
- EventBridge target delivery retries up to 185 times within 24 hours. The consumer DLQ covers messages already in SQS, not failed EventBridge-to-SQS delivery. No EventBridge target DLQ is configured. Monitor rule FailedInvocations separately; exhausted target retries can lose an event.

IAM: ProcessorRole gains only events:PutEvents on this custom bus. NotificationRole can ReceiveMessage/DeleteMessage/GetQueueAttributes only on the main queue, Publish only to this SNS topic, and write only its own pre-created log group. It has no DynamoDB or Cognito API permissions. The SQS queue policy permits events.amazonaws.com SendMessage only from this rule ARN and account. All Cognito settings and existing API roles remain unchanged. Notification log retention is 14 days. Structured JSON logs contain requestId, operation, orderId/eventId when available, SQS messageId/receiveCount, SNS message ID on success, and errorType on failure; raw message bodies and exception text are not logged.

### Verification after a separately approved deployment

1. Read the stack outputs: OrderEventBusName, NotificationQueueUrl, NotificationDeadLetterQueueUrl, and OrderNotificationTopicArn. Resolve NotificationFunction and NotificationLogGroup through stack resources; use the existing Cognito PKCE instructions below for an access token.
2. POST a valid order with orders/write, then poll GET with orders/read until PROCESSED. This status proves the DynamoDB transition, not SNS publication. Find `orderEventPublished` in the processor logs and `notificationPublished` in the notification logs for that order. Match eventId and confirm snsMessageId. Use `aws logs tail <log-group> --since 10m --profile order-platform --region us-east-1`.
3. Inspect the event source mapping state and main queue ApproximateNumberOfMessages/ApproximateNumberOfMessagesNotVisible. A successful test should drain; the DLQ should remain empty. Check EventBridge MatchedEvents/FailedInvocations, Lambda Errors, SNS NumberOfMessagesPublished, and SQS metrics. No email is expected because there are no subscribers. Note that partial-batch failures are logged and do not necessarily increment Lambda Errors.
4. To test DLQ behavior only after explicit approval for fault injection, send one deliberately invalid `{}` message to the main queue. Observe `notificationFailed` for the same messageId with increasing receiveCount, no SNS publish, and eventual arrival in the DLQ after the redrive threshold. Do not consume messages from the main queue to inspect it: that increments receive counts. Reading a DLQ message also changes its visibility/count; use queue metrics first. Do not purge, replay, delete, or change policies without approval.
5. Duplicate stream handling and EventBridge/SNS failures are covered by local mocked tests. Do not toggle live IAM, disable rules, or rewrite production order statuses as a test. A real subscription, an outbox, or persistent notification deduplication would require additional approved work.

## Cognito authentication (Milestone 3)

API Gateway validates JWT signature, Cognito issuer, expiry, and app-client audience (or the access token's client_id when aud is absent), then enforces one scope per route: POST requires `orders/write`, GET requires `orders/read`. An ID token lacks these access scopes and cannot authorize either route. Token verification runs in API Gateway, so no Cognito SDK or extra IAM permissions are added to the Lambdas. Missing/invalid tokens are rejected before the handler; existing business validation runs only after authorization. See [AWS JWT authorizer behavior](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-jwt-authorizer.html).

The new Essentials-tier user pool uses email sign-in, self-registration with verified email, and passwords of at least 12 characters with uppercase, lowercase, numbers, and symbols. The public Postman app client has **no client secret**, enables only the authorization-code OAuth grant, and issues 15-minute access/ID tokens and one-day refresh tokens. A resource server defines `orders/read` and `orders/write`. Both scopes are available to signed-in users: this milestone authenticates callers and checks scopes, but does not bind customerId or order ownership to a user. Existing order handlers and stream processing are unchanged.

Managed login v2 is configured with a Cognito prefix domain and a template-defined default branding style. CognitoDomainPrefix defaults to `order-platform-dev`, with the AWS account ID appended: `order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com` for the target account. Domain availability is not checked until an approved deployment. Override CognitoDomainPrefix if necessary; it must not contain Cognito-reserved terms aws, amazon, or cognito. The OAuth issuer is the **cognito-idp user-pool URL**, not the login domain. The Essentials tier enables managed login v2; do not reuse previous milestone cost estimates without accounting for Cognito usage. See [Cognito prefix domains](https://docs.aws.amazon.com/cognito/latest/developerguide/cognito-user-pools-assign-domain.html) and [managed-login branding](https://docs.aws.amazon.com/AWSCloudFormation/latest/TemplateReference/aws-resource-cognito-managedloginbranding.html).

### Postman login after approved deployment

1. Retrieve the stack outputs (read-only) and use ApiUrl as `baseUrl`:

   ```powershell
   aws cloudformation describe-stacks --stack-name aws-order-platform-dev --profile order-platform --region us-east-1 --query "Stacks[0].Outputs" --output table
   ```

2. Configure collection Authorization as **OAuth 2.0**, then configure a new token:

   | Postman setting | Value |
   | --- | --- |
   | Grant Type | Authorization Code (With PKCE) |
   | Authorize using browser | Enabled |
   | Callback URL | `https://oauth.pstmn.io/v1/browser-callback` (exactly, no trailing slash) |
   | Auth URL | CognitoAuthorizationEndpoint output |
   | Access Token URL | CognitoTokenEndpoint output |
   | Client ID | CognitoAppClientId output |
   | Client Secret | Leave blank |
   | Client Authentication | Send client credentials in body (client_id only; no secret) |
   | Scope | `openid email orders/read orders/write` |
   | Code Challenge Method | SHA-256 / S256 |
   | Code Verifier | Let Postman generate a fresh verifier |
   | State | Fresh random value for each authorization request |
   | Token placement | Authorization header, Bearer prefix |

3. Select Get New Access Token. In the browser, sign up with a test email, confirm the emailed code, then sign in. No user or password is embedded in the template. Select Use Token and use **Inherit auth from parent** on both requests. Send the access_token, not id_token. Keep tokens private and disable Share/Sync Token.

Postman sends `response_type=code`, an S256 code_challenge, state, and the registered redirect_uri to `/oauth2/authorize`; its `/oauth2/token` exchange sends the authorization code and the matching code_verifier. Cognito supports PKCE through these request parameters; there is no separate CloudFormation PKCE-required toggle on this app client. Do not use implicit/password/client-credentials grants or omit PKCE in the Postman flow. See [Cognito code-grant guidance](https://docs.aws.amazon.com/cognito/latest/developerguide/user-pool-settings-client-apps.html) and [Postman OAuth setup](https://learning.postman.com/docs/use/send-requests/authorization/oauth-20/).

### Authorized and unauthorized checks after deployment

| Test | Expected result |
| --- | --- |
| POST valid JSON with an access token containing orders/write | 201, PENDING, generated orderId |
| GET returned ID with orders/read access token | 200; poll until PROCESSED |
| POST and GET using No Auth, with inherited/manual Authorization headers removed | 401 |
| POST and GET with `Bearer invalid`, an expired token, or a wrong issuer/client token | 401 |
| Use id_token instead of access_token | 403 (required access scope absent) |
| Request a fresh read-only token with `openid email orders/read`, then POST | 403; GET still succeeds |
| Authenticated GET of unknown ID | 404 |
| Authenticated invalid POST body | 400 |

The sample order payload below is unchanged. Send `Authorization: Bearer <access_token>` on authorized requests. To test expiry, wait for the token's exp and disable automatic refresh. For negative tests, check that Postman is not silently adding another Authorization header. API Gateway error responses differ from handler `message` responses. Cognito login domain propagation can take a short time; redirect_mismatch means the callback differs from the registered URL. A valid JWT without the route scope is forbidden; obtain a new token with the required scope. Logout/revocation does not make API Gateway query Cognito for each request: independently validated JWTs can remain usable until expiry.

Local unit tests validate template security contracts and existing handler/worker behavior; they do not emulate Cognito or prove deployed JWT rejection. The checks above must be run after a separately approved deployment. SAM local invocation bypasses the managed JWT authorizer.

## Asynchronous order processing (Milestone 2)

The table publishes NEW_IMAGE stream records. OrderProcessorFunction uses Java 17 and consumes only INSERT events through a SAM-generated DynamoDB event source mapping. It also checks the event name in code. For a PENDING order, it performs a single UpdateItem with `SET #status = :processed` and condition `attribute_exists(orderId) AND #status = :pending`. The expression aliases the reserved status attribute. No extra read is needed. A failed condition means the item was already processed, deleted, or is no longer PENDING; the worker acknowledges it without overwriting the current state or recreating an item.

Streams deliver records at least once. The conditional write makes the status transition idempotent. Milestone 4 adds event publication after that transition; its dual-write gap and at-least-once notification behavior are documented above. No payments, inventory mutations, or Step Functions are added.

POST still returns 201 with PENDING. GET may already return PROCESSED on the first read, or initially return PENDING while the worker catches up. A strongly consistent GET reflects the stored state but does not wait for asynchronous processing. After an approved deployment, create an order and poll GET with a short delay until PROCESSED; do not assert that the first GET must be PENDING.

The mapping uses TRIM_HORIZON so inserts between stream enablement and mapping activation are not missed. Existing table items are not backfilled when streams are enabled. MODIFY records generated by the worker are filtered out, preventing recursive processing. Batch size is 10. ReportBatchItemFailures is enabled, and the handler stops at the first failure and returns its stream sequence number, so Lambda retries from that point. Previously processed records remain safe to replay. Missing failure sequence numbers cause a whole-batch exception instead of silent acknowledgement.

Retries and record age use -1 (retry until stream expiry); DynamoDB stream retention is 24 hours. A persistent bad record can block progress for its shard until it expires. There is no failure destination in this milestone, so expired records have no automatic recovery copy. Monitor the processor's ERROR logs and Lambda Errors/IteratorAge metrics. Success and conditional-skip events are logged as JSON without customer/product fields. Alerting and a failure destination are future work.

ProcessorRole grants UpdateItem only on the Orders table, DescribeStream/GetRecords/GetShardIterator only on that table's active stream ARN, and CreateLogStream/PutLogEvents only on its own 14-day log group. ListStreams requires Resource `*` because the action does not support resource-level IAM permissions; its statement limits the requested region to us-east-1. The API functions retain their existing separate read/write permissions. The worker does not receive GetItem, PutItem, DeleteItem, Scan, or table-management permissions.

Unit tests cover the conditional update request, duplicate delivery, condition failures, ignored MODIFY/REMOVE/non-PENDING events, partial failure checkpoints, malformed records, and empty batches. AWS references: [partial batch responses](https://docs.aws.amazon.com/lambda/latest/dg/services-ddb-batchfailurereporting.html), [stream retry parameters](https://docs.aws.amazon.com/lambda/latest/dg/services-ddb-params.html), and [DynamoDB IAM actions](https://docs.aws.amazon.com/service-authorization/latest/reference/list_dynamodb.html).

## API request and response

Send Content-Type: application/json to POST /orders:

```json
{"customerId":"customer-123","productId":"product-456","quantity":2,"price":19.99}
```

Returns 201, a Location header, and:

```json
{"orderId":"<generated UUID>","customerId":"customer-123","productId":"product-456","quantity":2,"price":19.99,"status":"PENDING"}
```

customerId and productId must be nonblank strings of at most 256 characters; surrounding whitespace is trimmed. quantity must be an integer from 1 to 2147483647. price must be a positive JSON number within DynamoDB's number precision/exponent limits; it is stored as a decimal, not binary floating point. Missing or invalid fields and malformed JSON return 400. Extra fields are ignored; clients cannot set orderId or status. Price is the unit price; no total or currency conversion is performed.

GET /orders/{orderId} returns 200 with the same order document, 404 with `{"message":"Order not found"}` for an unknown ID, or 400 for a missing/invalid path value. Storage failures return a generic 500 message.

## Build and test

Prerequisites: JDK 17, Maven, AWS CLI v2, AWS SAM CLI. Docker is only needed for optional SAM local invocation. Run from the repository root:

Use a current SAM CLI with CloudFormation schemas for UserPoolTier, ManagedLoginVersion, and AWS::Cognito::ManagedLoginBranding. SAM 1.104.0's bundled linter predates these resources; do not suppress those validation errors. For this milestone, a workspace-local SAM environment is used without changing global tooling. Recreate it with Python 3.12 if needed:

```powershell
python -m venv .aws-sam/tooling
.aws-sam/tooling/Scripts/python.exe -m pip install aws-sam-cli==1.171.0
```

The standard sam commands below assume a current CLI. To use the local installation, replace `sam` with `.aws-sam/tooling/Scripts/python.exe -m samcli`.

```powershell
mvn clean test
sam validate --lint --region us-east-1 --profile order-platform
sam validate --lint --template-file artifacts.yaml --region us-east-1 --profile order-platform
sam build --region us-east-1 --profile order-platform
```

If Maven's default repository is unwritable, use `mvn "-Dmaven.repo.local=$PWD/.m2/repository" clean test`. For SAM build, set `$env:MAVEN_OPTS="-Dmaven.repo.local=$PWD/.m2/repository"` first.

JUnit tests use mocked storage/SDK clients and do not contact AWS. They check validation, create/read/not-found/error behavior, JSON logging, DynamoDB requests, and template authentication contracts for both route scopes, issuer/client configuration, code-only public-client flow, callback, managed-login branding, and outputs. The YAML parser is test-scoped and is not packaged into Lambda. A successful local build does not verify deployed AWS integration or IAM enforcement.

## IAM and logging

Each function has a separate execution role trusted only by lambda.amazonaws.com. CreateRole grants only dynamodb:PutItem on the Orders table ARN; GetRole grants only dynamodb:GetItem on that ARN. ProcessorRole has the scoped update/stream permissions described above, including the region-limited ListStreams exception. No role grants Scan, Query, DeleteItem, or table-management permissions. Each role can create log streams and put log events only in its own pre-created CloudWatch log group; no CreateLogGroup permission is needed. SAM generates API Gateway's permission to invoke the corresponding API Lambda for each route. Deployment credentials need separate CloudFormation/SAM provisioning and iam:PassRole permissions; they are not runtime permissions.

Application logs are one JSON object per line, with level, requestId, operation, statusCode, orderId when available, and errorType on failures. Request bodies, customer/product identifiers, and exception messages are not logged. Lambda LoggingConfig uses Text to preserve the application's JSON line without double encoding. API access logs also contain JSON request/route/status fields. All log groups retain logs for 14 days.

## Deploy — only after explicit approval

Milestone 2 was deployed to aws-order-platform-dev after approval and verified with a PENDING-to-PROCESSED API test; see MILESTONE_2_CHANGE_SET.md for the deployment record. The following commands are retained for future updates, which require approval. Configure the order-platform CLI profile using your normal AWS credential process (for example SSO); do not put credentials in this repository. All commands target us-east-1. The main template also rejects other regions. The table name is `${AWS::StackName}-Orders` (for example, `aws-order-platform-dev-Orders`), allowing separate stacks to use separate tables; an existing table is not automatically adopted.

The existing development artifact stack is aws-order-platform-dev-artifacts. Reuse its bucket for future updates; Milestone 5 did not change that stack. For a fresh environment only, create the bucket stack using artifacts.yaml after approval. This avoids `--resolve-s3`, which would create a SAM-managed bucket outside these templates. Milestone 5 was subsequently deployed and tested after approval; see MILESTONE_5_DEPLOYMENT.md. The following commands are retained for future updates, which require separate approval. Even --no-execute-changeset uploads packages and creates a change set in AWS.

```powershell
$artifactBucket = aws cloudformation describe-stacks --stack-name aws-order-platform-dev-artifacts --region us-east-1 --profile order-platform --query "Stacks[0].Outputs[?OutputKey=='ArtifactBucket'].OutputValue | [0]" --output text
sam build --region us-east-1 --profile order-platform
sam deploy --template-file .aws-sam/build/template.yaml --stack-name aws-order-platform-dev --s3-bucket $artifactBucket --s3-prefix aws-order-platform-dev --capabilities CAPABILITY_IAM --region us-east-1 --profile order-platform --no-execute-changeset --no-confirm-changeset
aws cloudformation describe-change-set --stack-name aws-order-platform-dev --change-set-name <returned-change-set-name> --region us-east-1 --profile order-platform
```

Milestone 5 proposed changes from the original local review (the subsequently reviewed and executed change set is documented in MILESTONE_5_CHANGE_SET.md):

| Resource | Expected change |
| --- | --- |
| OrderWorkflow | Add Standard state machine, ASL substitutions and ERROR logging |
| OrderValidationFunction / PaymentSimulationFunction | Add two Java 17 workflow Tasks |
| ValidationRole / PaymentRole / OrderWorkflowRole | Add read-only validation, log-only simulation, and scoped task-invocation roles |
| ValidationLogGroup / PaymentLogGroup / WorkflowLogGroup | Add three 14-day log groups |
| Stack outputs | Add OrderWorkflowArn and OrderWorkflowLogGroupName |
| Four existing Lambda functions | Shared artifact gains new classes, so Code-only updates are expected; existing handler source/configuration is unchanged |
| All existing infrastructure definitions | No intended changes; CloudFormation may list dependent ARN evaluations |

After separate approval, create and review the actual change set before execution. Stop for any deletion, replacement, unrelated resource update, SNS subscription, automatic workflow trigger, or change to stream-worker lifecycle ownership. The account must be 839325698735. This local review is not a CloudFormation-generated change set; actual changes must be verified against live stack state. Execute only the reviewed change set after approval with `aws cloudformation execute-change-set --stack-name aws-order-platform-dev --change-set-name <reviewed-change-set-name> --region us-east-1 --profile order-platform`, then wait for UPDATE_COMPLETE. API callers still require Cognito access tokens; stream/notification processing remains independent of the new workflow. No AWS mutation, change-set creation/execution, subscription, user provisioning, or workflow start is performed during local implementation.

Copy ApiUrl into a Postman environment variable named baseUrl. Obtain and attach the access token as described above, then send POST `{{baseUrl}}/orders` with the sample JSON and GET `{{baseUrl}}/orders/<returned orderId>`. Check that an unknown ID returns 404 and invalid POST data returns 400 only with valid authorization. These are manual deployed smoke checks, not part of the local test suite.

For logs, find each function's LoggingConfig.LogGroup in the Lambda console or its CloudFormation log group resource, then:

```powershell
aws logs tail <log-group-name> --since 10m --region us-east-1 --profile order-platform
```

## Delete — destructive, only when ready

Deletion removes the Orders table and its data, the API, functions, IAM roles, log groups, the Cognito pool and users, event bus/rule, notification queues including DLQ contents, and SNS topic. Once Milestone 5 is deployed it also removes the workflow and its task resources; stop any active executions before deleting. Export any needed data first. Delete the application stack before emptying/deleting the separate artifact stack:

```powershell
sam delete --stack-name aws-order-platform-dev --region us-east-1 --profile order-platform
# Re-fetch if starting a new shell:
$artifactBucket = aws cloudformation describe-stacks --stack-name aws-order-platform-dev-artifacts --region us-east-1 --profile order-platform --query "Stacks[0].Outputs[?OutputKey=='ArtifactBucket'].OutputValue | [0]" --output text
# Verify this is the artifact bucket output before deleting its contents:
aws s3 rm "s3://$artifactBucket" --recursive --region us-east-1 --profile order-platform
sam delete --stack-name aws-order-platform-dev-artifacts --region us-east-1 --profile order-platform
```

The bucket must be empty for CloudFormation deletion. No resource is provisioned manually outside the two SAM templates.

AWS reference: [SAM HTTP API events](https://docs.aws.amazon.com/serverless-application-model/latest/developerguide/sam-property-function-httpapi.html).

