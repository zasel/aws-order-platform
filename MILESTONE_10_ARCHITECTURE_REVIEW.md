# Milestone 10: final architecture review

Reviewed 2026-11-11 from local templates, source, deployment records and Milestone 9 session evidence. This review made documentation changes only; it did not refresh AWS inventory or create infrastructure. Region: us-east-1. This is a learning architecture, not a production-readiness certification.

## Architecture and data flow

```mermaid
flowchart TB
  client["Postman / API client"]
  browser["Local React dashboard"]
  cognito["Cognito user pool\nSeparate REST and dashboard clients"]
  api["API Gateway HTTP API\nJWT authorizer + scopes"]
  create["CreateOrderFunction"]
  get["GetOrderFunction"]
  orders[("DynamoDB Orders")]
  stream["DynamoDB Streams\nINSERT filter / NEW_IMAGE"]
  processor["OrderProcessorFunction"]
  bus["EventBridge custom bus\nOrderProcessed rules"]
  queue["SQS notification queue"]
  dlq["SQS dead-letter queue"]
  notify["NotificationFunction"]
  sns["SNS notification topic"]
  publisher["AppSyncPublisherFunction"]
  appsync["AppSync GraphQL API\nQuery + publish mutation + subscription"]
  attachment["AttachmentFunction"]
  objects[("Private versioned S3 attachments")]
  secret["Secrets Manager\nAttachment-reference signing key"]
  kms["KMS customer-managed key"]
  operator["IAM-authorized operator"]
  workflow["Step Functions Standard\nRetry / Catch / Choice"]
  validate["OrderValidationFunction"]
  payment["PaymentSimulationFunction\nNo real payment or order write"]
  logs["CloudWatch Logs + native metrics\nAPI / Lambda / workflow / build"]

  client -->|"Code + PKCE sign-in"| cognito
  browser -->|"Code + PKCE sign-in"| cognito
  client -->|"REST access token"| api
  api -->|"POST /orders"| create
  api -->|"GET /orders/{orderId}"| get
  create -->|"PutItem: PENDING"| orders
  get -->|"GetItem"| orders
  orders --> stream
  stream --> processor
  processor -->|"Conditional update: PROCESSED"| orders
  processor -->|"PutEvents"| bus
  bus --> queue
  queue --> notify
  queue -->|"Redrive after repeated receives"| dlq
  notify -->|"Publish"| sns
  bus --> publisher
  publisher -->|"GetItem"| orders
  publisher -->|"IAM-signed mutation"| appsync
  browser -->|"Dashboard ID token: query / subscribe"| appsync
  appsync -->|"Query resolver GetItem"| orders
  appsync -->|"Subscription updates"| browser
  api -->|"POST attachment upload-url / download-url"| attachment
  attachment -->|"Check order exists"| orders
  attachment -->|"Read signing secret"| secret
  attachment -->|"Presign PUT/GET; HeadObject for download"| objects
  attachment -->|"Return URL + required headers"| client
  client -->|"Direct presigned PUT/GET bytes"| objects
  kms -.->|"Encryption"| objects
  kms -.->|"Encryption"| secret
  operator -->|"Explicit StartExecution"| workflow
  workflow --> validate
  validate -->|"Consistent GetItem"| orders
  workflow --> payment
  create -.-> logs
  processor -.-> logs
  notify -.-> logs
  api -.-> logs
  workflow -.-> logs
```

All eight Lambda functions emit logs; representative logging edges are shown to keep the diagram readable. IAM roles/policies authorize each service hop; Cognito tokens do not replace service execution roles. SNS publication is verified, but subscriber receipt is not established. The dashboard runs locally, not on AWS hosting. Step Functions is independent of the order stream lifecycle and has no automatic trigger.

```mermaid
flowchart LR
  github["GitHub main"] -->|"AWS CodeConnections\nPush detection disabled"| source["CodePipeline Source"]
  source --> build["CodeBuild\nMaven / Python / SAM lint, build, package"]
  build --> artifacts[("S3 pipeline + deployment artifacts")]
  build --> gate1["Manual ReviewBuild"]
  gate1 --> prepare["CloudFormation CHANGE_SET_REPLACE"]
  prepare --> gate2["Manual ReviewExactChanges"]
  gate2 --> execute["CloudFormation CHANGE_SET_EXECUTE"]
  execute --> app["Application stack"]
  sam["SAM templates / transform"] -.-> prepare
  planned["LOCAL ONLY Phase 2\nGetOrder live alias / versions\nCodeDeploy 10% for 5 minutes\nAlarms + automatic rollback"] -.-> app
```

## AWS service inventory across Milestones 1–9

| AWS service/tool | Purpose and evidence status |
| --- | --- |
| API Gateway | Deployed HTTP API for order CRUD subset and attachment capabilities; JWT scope enforcement, JSON access logs. This is not an API Gateway REST API product. |
| Lambda | Eight deployed Java 17 handlers: create, read, stream processor, notifications, validation, payment simulation, AppSync publisher, attachments. |
| DynamoDB and Streams | Deployed order persistence, consistent reads, conditional status transition and INSERT processing. Streams is a DynamoDB feature, not a Kinesis deployment. |
| Cognito | Deployed managed login, user pool, OAuth authorization-code + PKCE public clients; REST access tokens and separate dashboard ID tokens. |
| EventBridge | Deployed custom event bus and two rules fan out OrderProcessed to notifications and dashboard publication. |
| SQS | Deployed Standard notification queue, partial batch responses and redrive DLQ. Queue encryption uses SQS-managed encryption. |
| SNS | Deployed notification topic and acknowledged publications; no subscriber-delivery claim. |
| Step Functions | Deployed Standard read-only validation/payment-simulation workflow; explicit IAM start, retries and catches. |
| AppSync | Deployed GraphQL query/subscription API and IAM-only publishing mutation; DynamoDB and NONE data sources. Milestone 6 recorded a successful browser subscription run; that check was not repeated in Phase 1 final verification. |
| S3 | Deployed private versioned SSE-KMS attachments and separate deployment/pipeline artifacts. File bytes travel directly between client and S3. Milestone 7 recorded successful download; the later Phase 1 smoke test intentionally skipped download. |
| KMS | Deployed customer-managed key/alias protects attachments and signing secret; key policy and encryption-context restrictions supplement IAM. |
| Secrets Manager | Deployed generated signing secret for user/order-bound attachment references; not user passwords or OAuth tokens. |
| IAM and STS | Runtime/service roles, scoped policies, service-specific PassRole, temporary assumed-role sessions and caller-identity verification. |
| CloudFormation and AWS SAM | Deployed infrastructure ownership and reviewed updates/rollback; SAM builds/transforms application templates. SAM is tooling/transform, not another runtime hop. |
| CodePipeline | Deployed manual-only orchestration with two review gates; Phase 1 execution succeeded. |
| CodeBuild | Deployed Java/Python tests, SAM validation/build/package, test reports and build logs. |
| CodeConnections | Deployed GitHub repository integration; GitHub itself is an external service. |
| CloudWatch | Existing native metrics, structured log groups with 14-day retention, Logs Insights correlation; isolated Errors alarm created, inspected and deleted in Milestone 9. No persistent monitoring alarm/dashboard was established by that exercise. |
| CloudTrail | Event History inspected successfully; no configured trails found in Milestone 9. Management-event history is not durable application data-event capture. |
| X-Ray | Inspected/planned only: eight Lambdas PassThrough; Step Functions/AppSync tracing disabled. Enabling tracing stopped to avoid CloudFormation drift and conflict with Phase 2 guards. |
| CodeDeploy | Local Phase 2 implementation only, not deployed or exercised live. GetOrder-only Bootstrap precedes a separate Canary release. |

## Evidence and architecture limitations

- Phase 1 app and pipeline reached UPDATE_COMPLETE / Succeeded; see [Phase 1 final verification](MILESTONE_8_PHASE_1_DEPLOYMENT.md). The Phase 2 support Change Set creation request was interrupted; its completion was not established. No execution is authorized or asserted by this review.
- Milestone 9 Insights correlated fresh order `1da44450-7525-4fc8-90ea-963a9f41443b`: create to EventBridge acknowledgment 6.395 seconds, create to SNS publication 11.086 seconds. These are observed log-to-log timings, not isolated service latencies or an SLA. See [observability evidence](MILESTONE_9_OBSERVABILITY_REVIEW.md).
- Authentication/scopes do not implement per-customer order ownership. Dashboard queries can read known IDs; attachment references bind user/order, but order existence alone is not tenant authorization.
- POST has no client idempotency key. Stream/SQS retries are at least once. Conditional updates reduce duplicate transitions, but a crash between DynamoDB status update and PutEvents can lose an event; there is no transactional outbox/reconciliation repair.
- SNS may deliver duplicates; publish acknowledgment does not prove receipt. EventBridge target retries and consumer retry policies are separate. Publisher retries have no dedicated new failure destination.
- Step Functions simulates payment; there is no real payment provider or financial transaction. Its rollback semantics do not undo business data.
- CloudWatch business-level metrics, durable alarms, dashboards and active distributed tracing remain learning gaps. HTTP error responses can leave Lambda Errors at zero. CloudTrail Event History excludes data events and is limited to recent regional history.
- Phase 2 is not proof of a tested canary. Bootstrap may briefly disrupt GET permission/integration propagation; low traffic and alarm delay limit detection. Retained versions and rollback do not reverse external side effects.

## DVA-C02 coverage map

Use the current [official DVA-C02 guide](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02.html) as the scope authority; project completion is not complete exam preparation.

| Domain / tasks | Project evidence | Remaining practice |
| --- | --- | --- |
| Development: tasks 1–3 | SDK calls, APIs, Lambda triggers, choreography versus orchestration, messaging, serialization, conditional writes and consistent reads | Index/access-pattern design, caching, VPC dependencies, performance tuning, broader streaming and resilient third-party calls |
| Security: tasks 1–3 | Cognito bearer tokens, service roles, SigV4, KMS, encryption, secret storage and sanitized logs | Tenant isolation, cross-account access/encryption, identity federation variants and certificate handling |
| Deployment: tasks 1–4 | Maven artifacts, unit/integration checks, SAM/CloudFormation, CodeBuild/CodePipeline, approvals and observed stack rollback | Live versions/aliases/canary rollback, multiple environments, dynamic configuration and alternative deployment targets |
| Troubleshooting/optimization: tasks 1–3 | Structured JSON, order/event correlation, Logs Insights, native metrics, temporary alarm, CloudTrail audit and real IAM failure analysis | Active tracing/annotations, custom metrics/EMF, notification alerts, dashboards, concurrency profiling and caching |

Domain mappings follow AWS's [Development](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain1.html), [Security](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain2.html), [Deployment](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain3.html), and [Troubleshooting](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain4.html) task lists, checked 2026-11-11.

Next: use [the gap study guide](MILESTONE_10_DVA_STUDY_GUIDE.md), prioritizing unfinished canary/tracing practice and DynamoDB/security depth. No new deployment is needed to work through the scenario questions.
