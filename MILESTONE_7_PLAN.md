# Milestone 7: encrypted order attachments

## Status and scope

Inspected 2026-11-11 at Git revision 5265644. The checkout was clean and contained no Milestone 7 implementation, tests or requirements document. The existing artifacts.yaml S3 bucket is deployment storage with SSE-S3 (AES256), not application attachment storage; it remains unchanged. Milestones 1–6 were present.

The user named S3, KMS, Secrets Manager, presigned URLs and IAM without defining an application feature. This local implementation uses authenticated order attachments as the learning example. It is a proposed scope for approval, not a claim that previously specified Milestone 7 requirements existed. No AWS API mutations, deployment, artifact uploads, change-set creation/execution, commits or pushes were performed.

## Application behavior

- POST /orders/{orderId}/attachments/upload-url requires the existing REST Cognito authorizer and orders/write. Body: contentType, sizeBytes (1–5,242,880), checksumSHA256 (base64-encoded SHA-256). Allowed types: text/plain, application/pdf, image/png, image/jpeg.
- The handler verifies a canonical UUID order ID, a JWT subject, and that the order exists using consistent GetItem. It generates a random object UUID; callers cannot choose S3 keys or bucket names. Objects live under orders/{orderId}/users/{sub}/{objectId}.
- Response HTTP 200 contains link.url, link.method, link.headers, link.expiresInSeconds=300, attachmentToken, and referenceExpiresInSeconds=86400. Cache-Control is no-store. The upload URL signs Content-Length, Content-Type, SHA-256 checksum, explicit SSE-KMS/key ARN and If-None-Match: *. The local offline signer test verifies these headers really are signed. Send exactly the returned headers (Host and Content-Length are normally set by the HTTP client).
- Upload the original bytes directly to S3 with PUT. The SHA-256 checksum binds the URL to the intended bytes; S3 checks the checksum. Conditional creation prevents overwriting that key on reuse. A repeated upload to an already-created key can return 412; it is not a second new attachment.
- POST /orders/{orderId}/attachments/download-url requires orders/read and body {"attachmentToken":"..."}. The HMAC-SHA256 reference is bound to the same order, Cognito sub and a 24-hour expiry. Invalid/tampered/cross-user/cross-order/expired references return 400. The handler checks order existence and HeadObject, then returns a five-minute GET URL forcing attachment download/application/octet-stream. It never proxies object bytes.
- Missing order returns 404. Missing/inaccessible S3 object returns 404. With no ListBucket permission S3 can return 403 for a missing key, so 403/404 are deliberately mapped to the same user response; an attachmentUnavailable log preserves the exception type for diagnosis. Other service failures return a generic 500. Missing authentication returns 401. Gateway scope failures are rejected before Lambda.
- No Orders writes, status changes, notifications, workflow executions or pipeline events are added. No dashboard UI changes or S3 browser CORS configuration are included; use PowerShell/Postman for uploads/downloads.

## Secrets Manager and KMS

CloudFormation generates a 64-character random signing secret; it is never embedded in the template, environment variables or outputs. The Lambda gets only its ARN and reads AWSCURRENT with GetSecretValue. A five-minute in-memory cache returns defensive copies and fails closed when refresh fails. It is used for attachment references, not as a client password or a payment credential. References are signed, not encrypted, and contain UUID identifiers and expiry, never the secret. Their possession alone does not bypass Cognito.

One symmetric customer-managed KMS key encrypts the S3 objects and signing secret. Automatic KMS key rotation is enabled. S3 Bucket Keys are disabled so the S3 encryption context is the object ARN. IAM permits S3 cryptographic use only through s3.us-east-1.amazonaws.com with context under this bucket's /orders/* prefix, and secret decryption only through secretsmanager.us-east-1.amazonaws.com with the exact SecretARN context. The key's standard account-root policy enables account IAM delegation; Resource '*' in that key policy means this key, not all account keys. The application role has no KMS administration permissions.

AWS references: [SSE-KMS encryption context](https://docs.aws.amazon.com/AmazonS3/latest/userguide/specifying-kms-encryption.html), [Secrets Manager encryption and ViaService](https://docs.aws.amazon.com/secretsmanager/latest/userguide/security-encryption.html), [presigned request age restrictions](https://docs.aws.amazon.com/AmazonS3/latest/userguide/bucket-policy-s3-sigv4-conditions.html), [conditional writes](https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes.html).

## IAM and storage controls

AttachmentRole can only:

1. GetItem on the existing Orders table.
2. GetObject/PutObject under the new bucket's orders/* prefix; no ListBucket, delete, ACL, policy, multipart-management or other-bucket permissions.
3. GenerateDataKey/Decrypt on AttachmentKey via S3 with the expected encryption context.
4. GetSecretValue for AttachmentSigningSecret only; no secret creation/update/rotation/list permissions.
5. Decrypt AttachmentKey through Secrets Manager for that exact secret only.
6. CreateLogStream/PutLogEvents inside AttachmentLogGroup log streams only (14-day retention).

SAM generates two API invocation permissions for the new function/routes. No permissions are added to existing Lambda roles. Structured logs include operation/status/orderId/requestId/errorType only; no secret values, attachment references, signed URLs, JWTs, bodies or customer identifiers. Presigning itself is offline: it does not prove the role, KMS policy or bucket policy works when S3 receives the eventual request.

The new bucket blocks all public-access modes, disables ACLs with BucketOwnerEnforced, enables versioning, defaults to SSE-KMS, explicitly denies HTTP and uploads with missing/wrong encryption headers/key ARN, and rejects presigned requests older than 300,000 ms. Lifecycle expires current learning objects after seven days, removes noncurrent versions seven days after they become noncurrent, removes expired delete markers, and aborts incomplete multipart uploads after one day. Current-version expiration creates a delete marker; it is not immediate permanent deletion of all versions. Stored bytes can remain about fourteen days for an otherwise untouched object, plus asynchronous lifecycle processing. The application uses single PUT only and cannot initiate multipart uploads. No replication is configured. Versioning was added during change-set preparation at the user's explicit request and is covered by template tests.

Bucket, bucket policy, KMS key and secret use DeletionPolicy/UpdateReplacePolicy Retain to avoid accidental data/key loss and preserve the retained bucket's guardrails. Retained resources can incur charges after stack deletion and require a separately approved cleanup plan. Lifecycle expiry continues even if the bucket is retained. KMS alias, function, role and log group follow normal stack deletion. Do not schedule key deletion until all dependent data and secrets are handled.

## Proposed CloudFormation changes (offline review only)

| Action | Logical ID | Transformed resource type |
| --- | --- | --- |
| Add | AttachmentKey | AWS::KMS::Key |
| Add | AttachmentKeyAlias | AWS::KMS::Alias |
| Add | AttachmentSigningSecret | AWS::SecretsManager::Secret |
| Add | OrderAttachmentsBucket | AWS::S3::Bucket |
| Add | OrderAttachmentsBucketPolicy | AWS::S3::BucketPolicy |
| Add | AttachmentLogGroup | AWS::Logs::LogGroup |
| Add | AttachmentRole | AWS::IAM::Role |
| Add | AttachmentFunction | AWS::Lambda::Function |
| Add | AttachmentFunctionUploadUrlPermission | AWS::Lambda::Permission (generated by SAM) |
| Add | AttachmentFunctionDownloadUrlPermission | AWS::Lambda::Permission (generated by SAM) |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api; two new authenticated paths |

Eight resources are authored in SAM; translation produces ten additions. No existing resource source definitions change; adding function HttpApi events expands the existing API definition. All existing API paths/authentication, Cognito clients/branding, AppSync, Orders/Streams, EventBridge/SQS/SNS and Step Functions definitions match the pre-edit local baseline. No removals or replacements are intended.

The root Maven artifact is shared, so future packaging may also update Code for the seven existing Lambda functions (AppSyncPublisherFunction, OrderValidationFunction, PaymentSimulationFunction, OrderProcessorFunction, NotificationFunction, CreateOrderFunction, GetOrderFunction). CloudFormation can report dependency reevaluations. Those exact actions/replacement flags must be reviewed in a future, separately authorized change set. This is an offline comparison, not a live AWS drift assessment or a change set. artifacts.yaml is unchanged. New outputs are identifiers only: OrderAttachmentsBucketName, AttachmentKmsKeyArn, AttachmentSigningSecretArn.

## Local validation

- Maven clean test: **121 tests, zero failures/errors/skips** (101 existing plus 20 new attachment/template tests).
- SAM build: **succeeded**, all eight Java 17 functions built.
- SAM validate --lint: **passed**, current workspace SAM CLI with profile order-platform / region us-east-1.
- Offline SAM translation: **10 additions, OrdersApi expanded, no deleted or otherwise changed existing definitions**. Shared code uses a common placeholder only for this local semantic comparison; no S3 objects were uploaded.
- Initial failures: sandbox blocked Maven dependency download (retried with network access); malformed/trailing JSON initially returned 500 (fixed to 400, covered by tests). The final full test run passes.
- No deployed S3/KMS/Secrets Manager or presigned upload/download tests were run. Live IAM evaluation, actual S3 checksum/length enforcement, secret generation/decryption, TTL expiry, overwrite prevention and negative auth tests remain future post-approval checks.

Commands used locally:

```powershell
mvn -o '-Dmaven.repo.local=C:\Projects\aws-order-platform\.m2\repository' clean test
$env:SAM_CLI_TELEMETRY = '0'
$env:MAVEN_OPTS = '-Dmaven.repo.local=C:\Projects\aws-order-platform\.m2\repository'
.\.aws-sam\tooling\Scripts\python.exe -m samcli build --profile order-platform --region us-east-1
.\.aws-sam\tooling\Scripts\python.exe -m samcli validate --lint --profile order-platform --region us-east-1
```

## Security issues and limitations

- **No order ownership model exists in Milestones 1–6.** Knowing an order ID plus valid REST scopes allows a user to create their own attachment namespace under that order. The new routes prevent reading another user's attachments/references, but do not establish that the user owns the order. Add persisted order-owner claims and authorization before real customer data.
- Signed S3 URLs are bearer capabilities and are reusable until expiry, regardless of later Cognito logout. Never print/share them or enable request/response body or SDK wire logging. Use HTTPS. Lambda temporary credentials can make URLs expire earlier than five minutes. There is no individual URL revocation API here.
- The Lambda role can access all orders/* objects; isolation is enforced in handler logic, not a distinct IAM role/session per customer. A compromised role is not limited to one customer. Account IAM/KMS administrators remain privileged.
- MIME allowlisting does not inspect file contents. There is no antivirus/malware scan, attachment approval, quarantine or document parsing. SHA-256 ensures byte integrity, not safety. Downloads force a generic attachment, but sample data only is appropriate.
- The API bounds requested size at 5 MiB and the tested presigner signs the exact Content-Length and checksum. Actual S3 enforcement must still be verified after deployment. This is a single-PUT design; browser-direct uploads are not supported without an approved CORS addition. No bandwidth quotas, user quotas or throttling/WAF changes were added.
- There is no attachment metadata table, list API, delete API or reissue-by-ID API. Keep the reference securely; losing it or its 24-hour expiry prevents further API download requests even though the object may remain until seven-day lifecycle deletion. An already issued download URL can survive reference expiry briefly until its own expiry.
- KMS automatic rotation preserves old ciphertext access; **Secrets Manager value rotation is not configured**. Replacing the signing secret invalidates existing references and the five-minute cache can temporarily differ across warm environments. Production rotation needs versioned references and an overlap/previous-key verification strategy; do not rotate ad hoc expecting old references to work.
- A missing-object 403 and a policy-denied 403 intentionally have the same external 404 response. Use attachmentUnavailable logs and separately approved live IAM diagnostics to distinguish configuration faults.
- No S3 CloudTrail data events or access-log destination are added, so object reads/writes are not independently audited by this milestone. Lambda logs audit URL issuance, not use of each URL.
- Retention, lifecycle deletion and billable KMS/Secrets Manager resources require operational cleanup decisions. No pricing estimate is asserted here; no resources were created.

The user subsequently authorized creation of an unexecuted Milestone 7 change set; see MILESTONE_7_CHANGE_SET.md for the actual review once creation completes. Execution still requires approval.
