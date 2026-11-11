# Milestone 7 deployment and verification

**Latest status: all ten requested resumed checks PASS**, including real presigned SSE-KMS upload/download, object versioning and byte-for-byte integrity, REST endpoints, unauthorized 401 responses, log inspection and AppSync infrastructure health. The optional authenticated AppSync query remains separately blocked by an expired dashboard ID token; it did not block S3 testing. See the successful resumed verification section below. Earlier expired-REST-token results are historical.

Executed the explicitly approved CloudFormation change set samcli-deploy1794406730 on 2026-11-11 for stack aws-order-platform-dev, AWS profile order-platform, region us-east-1, account 839325698735. CloudFormation reached **UPDATE_COMPLETE** without reported deployment failures. Verification readback began 2026-11-11T14:24:44.544123Z.

Only the approved change set was executed. No additional infrastructure changes, frontend deployment, new change set, SNS subscriptions, workflow triggers/executions, commits or pushes were made.

## Initial deployment verification (historical)

| Requested check | Result | Evidence / limitation |
| --- | --- | --- |
| 1. All ten additions CREATE_COMPLETE | **PASS** | Individually listed below; all have physical IDs and CREATE_COMPLETE status. |
| 2. Private, versioned SSE-KMS S3 bucket | **PASS** | All four public access blocks true; GetBucketPolicyStatus IsPublic=false; versioning Enabled; default encryption aws:kms with the expected key ARN. |
| 3. KMS automatic rotation | **PASS** | KeyManager=CUSTOMER, KeyState=Enabled, KeyRotationEnabled=true. |
| 4. Secret exists without exposure | **PASS** | DescribeSecret returned metadata, the expected KMS key ARN and an AWSCURRENT version. GetSecretValue was never called. |
| 5. Valid Cognito REST access token | **FAIL — expired** | Local JWT expiry was 2026-11-09T21:25:58Z, before this run. Type access; client_id 1lb9id499flrnghgg28nfr9ktr. Token was not printed, sent to an API, or accepted as valid. |
| 6. Five-minute upload URL | **BLOCKED / NOT RUN** | Stopped at check 5 as explicitly instructed. |
| 7. Encrypted attachment upload | **BLOCKED / NOT RUN** | No test upload or attachment record was created. |
| 8. Verify object and KMS encryption | **BLOCKED / NOT RUN** | Bucket configuration was verified; no object-level encryption claim is made. |
| 9. Download and compare contents | **BLOCKED / NOT RUN** | No presigned download URL generated or used. |
| 10. Unauthorized requests return 401 | **BLOCKED / NOT RUN** | No API requests were sent after the stop condition. |
| 11. Lambda errors and log redaction | **BLOCKED / NOT RUN** | No post-deployment runtime/log inspection was performed after the stop condition. Code/tests previously checked log redaction; that is not a live runtime result. |
| 12. Existing order API and AppSync operational | **BLOCKED / NOT RUN** | Existing definitions/code were preserved by the approved change set, but operational smoke tests were not performed in this run. |

The deployment succeeded. At that initial stop, runtime end-to-end verification was incomplete. The subsequent successful resumed verification below supersedes the initial blockers; this table is retained as history.

## Created resources

Every entry below was verified CREATE_COMPLETE:

| Logical ID | Physical ID |
| --- | --- |
| AttachmentFunction | aws-order-platform-dev-AttachmentFunction-AxXwimnplIdX |
| AttachmentFunctionDownloadUrlPermission | aws-order-platform-dev-AttachmentFunctionDownloadUrlPermission-8gElFIs9XmO9 |
| AttachmentFunctionUploadUrlPermission | aws-order-platform-dev-AttachmentFunctionUploadUrlPermission-nlfe6H0KQjE2 |
| AttachmentKey | af585caf-1713-4ffd-87e8-bb2c8245c310 |
| AttachmentKeyAlias | alias/aws-order-platform-dev-attachments |
| AttachmentLogGroup | aws-order-platform-dev-AttachmentLogGroup-tGttsr4mAprF |
| AttachmentRole | aws-order-platform-dev-AttachmentRole-zXiSi1NzvPzO |
| AttachmentSigningSecret | arn:aws:secretsmanager:us-east-1:839325698735:secret:AttachmentSigningSecret-2Qc3QxXtxS3D-EiVbzZ |
| OrderAttachmentsBucket | aws-order-platform-dev-orderattachmentsbucket-w96zgj8xmhm5 |
| OrderAttachmentsBucketPolicy | aws-order-platform-dev-orderattachmentsbucket-w96zgj8xmhm5 |

Expected encryption key: arn:aws:kms:us-east-1:839325698735:key/af585caf-1713-4ffd-87e8-bb2c8245c310. Resource identifiers and ARNs are public configuration identifiers, not credentials or secret values.

## Resume requirements

Obtain a fresh access token with Authorization Code + PKCE using the existing REST/Postman app client 1lb9id499flrnghgg28nfr9ktr, requesting openid email orders/read orders/write. Replace .aws-sam/access-token.txt privately; do not paste it into chat. The dashboard client/ID token cannot substitute for this REST token.

Authenticated AppSync smoke testing also needs a currently valid dashboard-client ID token in .aws-sam/dashboard-id-token.txt (client 6dpk8u9p1dka6aj5ean5g93fnn). Its file was not inspected after the expired REST-token stop, so no current validity claim is made.

Once resumed, verify token signature/issuer/client/scopes/expiry without printing it, then run checks 6–12. Use an existing sample order for the attachment. Keep signed URLs and attachment references only in process memory; never put them in logs, command-line arguments or documentation. Read the secret only indirectly through the deployed handler's normal operation; do not fetch its value for diagnostics. A small uploaded test object will be subject to the approved bucket's versioning/lifecycle rules. IAM/key/bucket fixes would require separate approval; do not make infrastructure changes during verification.

Ignored local evidence: .aws-sam/milestone7-deployment-verification.json. The report contains only resource identifiers, status metadata, and safe JWT type/client/expiry metadata. No secret values, tokens, or presigned URLs were exposed or generated by the verification run.

## Successful resumed runtime verification — 2026-11-11

The refreshed REST access token passed local RS256 signature verification against Cognito JWKS, expected issuer/type/client checks, expiry checks and both orders/read and orders/write scope checks. It was issued to REST client 1lb9id499flrnghgg28nfr9ktr and valid until 2026-11-11T14:44:15Z. Runtime tests began at 2026-11-11T14:36:54.470997Z and completed while it was valid. AWS profile order-platform, region us-east-1, stack aws-order-platform-dev. No infrastructure changes were made.

| Requested resumed check | Result | Evidence |
| --- | --- | --- |
| 1. Token expiry and scopes | **PASS** | Cryptographic signature, issuer, client, token_use=access, expiry and orders/read + orders/write validated privately. |
| 2. Presigned upload URL | **PASS** | Authenticated upload-url route returned HTTP 200 and no-store. Response and signed query both specify 300 seconds. Expected HTTPS bucket endpoint/method verified. |
| 3. Upload small test file | **PASS** | PUT of a 47-byte text attachment returned HTTP 200 using the exact returned signed headers, including SSE-KMS key ARN, SHA-256 checksum, content type/length and If-None-Match. |
| 4. SSE-KMS and versioning | **PASS** | HeadObject returned ServerSideEncryption=aws:kms, the expected CMK ARN, ContentLength=47 and a non-null VersionId. ListObjectVersions confirmed that exact key/version is latest. |
| 5. Presigned download URL | **PASS** | Authenticated download-url route returned HTTP 200; GET signature expiration is 300 seconds. |
| 6. Download integrity | **PASS** | GET returned HTTP 200; downloaded bytes equal uploaded bytes and SHA-256 comparison matched. |
| 7. Unauthorized requests | **PASS** | Requests without Authorization returned HTTP 401 for POST /orders, GET /orders/{orderId}, POST upload-url and POST download-url. |
| 8. Lambda logs and credential exposure | **PASS within observation window** | Attachment, Create, Get, Processor, AppSyncPublisher and Notification log groups showed zero error entries and zero known-capability/credential-pattern exposure indicators. Scope/limitations below. |
| 9. Existing REST endpoints | **PASS** | A single fresh sample POST /orders returned 201/PENDING; GET returned 200/PROCESSED. Existing orders were not changed. |
| 10. AppSync infrastructure | **PASS** | GraphQL API, getOrder/publishOrderUpdate resolvers and Orders data source readable; Cognito default and IAM additional authentication intact; publisher Lambda Active/Successful. Fresh order also produced appSyncUpdatePublished. |

Separate authenticated AppSync query: **BLOCKED, not treated as an S3 failure**. The dashboard ID token expired at 2026-11-09T21:15:02Z. It was not sent to AppSync. Refresh only that token if a new Cognito-authorized GraphQL query or subscription smoke test is desired. Backend IAM publication succeeded during this run.

### Correlation and stored-object evidence

- Fresh sample order: fc501c43-5751-497a-b7ac-9f9001ad1f80.
- S3 object version: ElSYEQoEpWAdRChhk7KxII3yWD7Bxix0, confirmed latest.
- Object size: 47 bytes; SSE-KMS key arn:aws:kms:us-east-1:839325698735:key/af585caf-1713-4ffd-87e8-bb2c8245c310.
- Processor/EventBridge/AppSync/notification event ID: ca992c3f-414a-45c4-c7f8-032b1ed83b28.
- SNS message ID: 2f451c50-a411-502d-9731-7f3edbc4111f.
- Logs correlated to the fresh order: attachmentUploadUrl, attachmentDownloadUrl, createOrder, getOrder, orderEventPublished, processOrder, appSyncUpdatePublished and notificationPublished.
- Main SQS queue and notification DLQ each reported zero visible, in-flight and delayed messages after processing.
- Stack remained UPDATE_COMPLETE. No runtime code/infrastructure fix was needed.

The test used the deployed Lambda's normal Secrets Manager retrieval/HMAC flow. The verification client did not call GetSecretValue or retrieve/display the raw secret. Successful reference issuance and validation and encrypted transfers demonstrate the deployed handler's required secret/KMS/S3 access for this path. This is not a negative-permission proof for every unrelated key/resource.

Tokens, signed URLs and attachment references existed only in verification-process memory and were not saved into reports, command-line arguments or documentation. Log checks compared known in-memory tokens, references and URLs and searched recognizable JWT/SigV4/SecretString patterns, reporting only counts. **The raw secret value was intentionally not fetched**, so no exact secret-value comparison was performed. Structured handler code logs only metadata, and checked live entries showed no exposure indicators; this is not a guarantee against every possible secret format or future logging change. CloudWatch ingestion can lag, and queue counts are approximate observations. URL lifetimes were checked in generated signatures; the harness did not wait five minutes to exercise expiration denial.

The sample order and one versioned object are intentionally left as test data under the approved seven-day current/seven-day noncurrent lifecycle rules. No existing record/object was overwritten or deleted. No bucket-policy, key-policy, IAM, Cognito, AppSync or other infrastructure changes, frontend deployment, SNS subscriptions, workflow triggers/executions, commits or pushes were performed.

Current ignored evidence: .aws-sam/milestone7-runtime-verification.json (all ten resumed tests PASS) and .aws-sam/milestone7-deployment-verification.json (renewed token and storage/security prechecks). Reports include safe status/resource metadata only. The earlier token-stop evidence above is retained in this document even though the local precheck JSON was refreshed.
