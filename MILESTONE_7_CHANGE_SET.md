# Milestone 7 CloudFormation change set review

Created 2026-11-11 using AWS profile order-platform, region us-east-1, account 839325698735.

- Stack: aws-order-platform-dev.
- Final change set: **samcli-deploy1794406730**.
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/samcli-deploy1794406730/aecd9dba-b180-4808-bc01-13f6aef9e4c2.
- Initial review status: **CREATE_COMPLETE / AVAILABLE**. Subsequently executed after explicit user approval on 2026-11-11; stack reached UPDATE_COMPLETE. See MILESTONE_7_DEPLOYMENT.md for resource verification and the expired-token stop.
- Running stack remains UPDATE_COMPLETE.
- Existing parameters retained: DashboardCallbackUrl=http://localhost:5173/ and CognitoDomainPrefix=order-platform-dev.

## Pre-creation and final processed-template verification

1. **Private, versioned SSE-KMS bucket:** all four PublicAccessBlock flags are true, ACLs are disabled with BucketOwnerEnforced, VersioningConfiguration.Status is Enabled, and default encryption uses AttachmentKey.Arn with aws:kms. Bucket policy requires TLS and explicit SSE-KMS using that key. Versioning was absent from the initial local implementation; it was added before this change set, with tests. Current objects expire after seven days, noncurrent versions expire seven days after becoming noncurrent, and expired delete markers are cleaned up. Versioning can retain billed bytes longer than current-version expiry; lifecycle is asynchronous.
2. **KMS:** new symmetric customer-managed key has EnableKeyRotation=true. Standard account-root key policy permits account IAM delegation; Resource '*' in this key policy refers to this key, not every key. Application key use is limited to its ARN, required cryptographic operations, service and encryption contexts; no application key-administration permissions.
3. **Presigned URLs:** both upload and download signatures last five minutes; bucket policy also limits query-string signature age to 300,000 ms. Upload signs exact content length, content type, SHA-256 checksum, explicit SSE-KMS/key ARN and If-None-Match: *. Download uses GetObject on the encrypted object; decryption is authorized through S3 and bytes travel over HTTPS. Offline signer tests verify the required upload headers. Actual S3/KMS request acceptance remains a future live test after execution approval.
4. **Secrets:** CloudFormation generates the signing secret. No SecretString literal, dynamic secret value output, or plaintext secret environment variable is present. Only secret ARN is exposed as an identifier. The handler caches AWSCURRENT for five minutes, uses the secret for HMAC references, returns no secret value, and logs only operation/request/status/order/error-type metadata. Tests check failure redaction and that signed capabilities are not logged. No real secret value was retrieved or printed during this review.
5. **IAM:** AttachmentRole grants only Orders GetItem; new-bucket orders/* GetObject/PutObject; exact-secret GetSecretValue; exact-key GenerateDataKey/Decrypt via S3 with object-prefix encryption context; exact-key Decrypt via Secrets Manager with exact SecretARN context; and own log-stream writes. No bucket listing/delete, secret updates, KMS administration, unrelated bucket/table access, SNS publish, workflow start or EventBridge permissions. SAM adds two API-to-Lambda invocation permissions for the new routes.
6. **Routes:** POST /orders/{orderId}/attachments/upload-url requires CognitoJwtAuthorizer plus orders/write. POST /orders/{orderId}/attachments/download-url requires the same authorizer plus orders/read. Final processed API security definitions were checked, not only source SAM events. Existing route definitions and security remain identical.
7. **Milestones 1–6:** deployed/proposed processed templates compare identically for every existing resource except OrdersApi, which adds exactly these two paths. Existing Lambda Code, workflow/schema artifacts, roles, table/streams, EventBridge/SQS/SNS, AppSync, Cognito/branding, logs and workflow definitions are unchanged. No SNS subscriptions or automatic workflow triggers are introduced. No frontend hosting changes.
8. **No replacement/deletion:** the final change set contains no Remove action, no Replacement=True, and no Replacement=Conditional. OrdersApi modification is Replacement=False.
9. **Costs:** incremental resource and request/storage costs are described below. Retained resources can continue billing after stack deletion.

## Exact final resource changes

| Action | Logical ID | Resource type | Replacement |
| --- | --- | --- | --- |
| Add | AttachmentFunction | AWS::Lambda::Function | N/A |
| Add | AttachmentFunctionDownloadUrlPermission | AWS::Lambda::Permission | N/A |
| Add | AttachmentFunctionUploadUrlPermission | AWS::Lambda::Permission | N/A |
| Add | AttachmentKey | AWS::KMS::Key | N/A |
| Add | AttachmentKeyAlias | AWS::KMS::Alias | N/A |
| Add | AttachmentLogGroup | AWS::Logs::LogGroup | N/A |
| Add | AttachmentRole | AWS::IAM::Role | N/A |
| Add | AttachmentSigningSecret | AWS::SecretsManager::Secret | N/A |
| Add | OrderAttachmentsBucket | AWS::S3::Bucket | N/A |
| Add | OrderAttachmentsBucketPolicy | AWS::S3::BucketPolicy | N/A |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api | False; two authenticated paths only |

**Totals: 10 additions, 1 modification, 0 replacements, 0 deletions.** There are no existing Lambda code updates in this final preview.

New outputs contain identifiers only: OrderAttachmentsBucketName, AttachmentKmsKeyArn, AttachmentSigningSecretArn.

## Packaging and preview refinement

An initial unexecuted preview (samcli-deploy1794406598) included shared-package code updates and a dynamic conditional replacement of AppSyncPublisherPermission through OrderDashboardRule.Arn. It did not meet the user's no-replacement requirement. It was never executed and was deleted after inspection.

For the final preview, the built deployment input preserves all seven deployed existing Lambda CodeUri references, the existing workflow DefinitionUri and GraphQL schema DefinitionS3Location. Only the new AttachmentFunction points to the new build. This is appropriate because no existing application handler changed. The final CloudFormation processed-template comparison confirms only OrdersApi differs among existing resources. A normal future build/package of the shared root artifact may again propose existing-function updates; preserve deployed references or review them explicitly in any future change set.

Backend ZIP and template artifacts were uploaded to the existing artifact bucket under milestone-7. Existing artifacts.yaml/artifact stack were not updated. No application resources were provisioned by creating the preview; the new KMS key, secret, bucket and Lambda do not exist until execution. The ARN outputs are unresolved references in the proposed template, not fetched secret values.

## Validation results

- Maven clean test: **121 passed**, zero failures/errors/skips, including versioning/lifecycle checks.
- SAM build: **succeeded**, eight local Java functions built.
- SAM validate --lint: **passed** after the versioning update.
- Final live deployed/proposed processed-template comparison: **10 additions; only OrdersApi modified; all other existing resources identical**.
- Stack status after creation: UPDATE_COMPLETE. Final change set remains AVAILABLE.
- No authenticated API calls, attachment uploads/downloads, secret-value reads, key use, workflow starts, or notification test events were performed in this change-set task. Live runtime IAM/encryption validation is pending separately approved execution.

## Incremental ongoing costs

Public USD rates checked 2026-11-11; estimate is incremental Milestone 7 cost, not the whole platform bill, and excludes tax/credits:

| Item | Rate / implication |
| --- | --- |
| One customer-managed KMS key | Initially $1/month, prorated hourly. The first two rotations each add another $1/month in stored key-material cost; further rotations do not increase that storage charge. |
| KMS symmetric requests | $0.03 per 10,000 at the published example rate; eligible 20,000-request monthly free tier is shared and may already be used. S3 Bucket Keys are disabled, so this design does not receive their request reduction. |
| One Secrets Manager secret | $0.40/month, prorated; API calls $0.05 per 10,000. Five-minute per-environment caching reduces calls but concurrency/cold starts still fetch. |
| S3 | Stored current/noncurrent versions, PUT/GET/HEAD requests, retained deployment artifacts, and applicable data transfer are usage based. Versioning increases stored-byte retention. No fixed bucket charge is assumed. |
| Lambda, HTTP API, CloudWatch | Incremental request/compute/log ingestion/storage usage; existing free-tier/credits eligibility varies. No new always-on frontend server or hosted frontend service. |

Initial fixed monthly resource baseline is approximately **$1.40 plus usage**. After the first and second KMS rotations it can become about $2.40 and $3.40 plus usage, respectively. These are not total workload estimates or a cost cap. Key/secret/bucket/bucket-policy Retain policies mean resources and charges can survive stack deletion; require an approved cleanup plan. KMS automatic key-material rotation is distinct from Secrets Manager signing-value rotation, which is not configured.

Sources: [AWS KMS pricing](https://aws.amazon.com/kms/pricing/), [AWS Secrets Manager pricing](https://aws.amazon.com/secrets-manager/pricing/), [Amazon S3 pricing](https://aws.amazon.com/s3/pricing/).

## Remaining security and approval boundary

Existing orders still lack owner claims: attachment references are user-bound, but a scoped user who knows an order ID can create their own attachment namespace under it. No malware scanning, per-user quota, attachment list/delete/reissue API, S3 browser CORS, or S3 object-level audit trail is introduced. Signed URLs are bearer capabilities valid briefly even after Cognito logout; do not expose them in logs. Secret-value rotation needs reference versioning/overlap planning. Full limitations remain in MILESTONE_7_PLAN.md.

The user subsequently approved execution of this exact change set. It was executed and the stack reached UPDATE_COMPLETE; see MILESTONE_7_DEPLOYMENT.md. No infrastructure changes beyond that approved execution, frontend deployment, SNS subscription, commit or push were performed.
