# Milestone 8 Phase 1 — source publication and application deployment

Current status (2026-11-11): **Milestone 8 Phase 1 complete**. Stack `aws-order-platform-dev` is **UPDATE_COMPLETE**, and execution `f220f2f0-64ff-4f4a-85b6-bc3d8ceb4206` is **SUCCEEDED**. All eight Lambda functions are Active / Successful. Cognito authentication, POST /orders, DynamoDB Streams processing, EventBridge fan-out to SNS and AppSyncPublisher, and S3 presigned upload passed. S3 download was intentionally skipped; browser AppSync subscription delivery and SNS subscriber receipt were not tested. Earlier failures, expired-token checkpoints and restrictions below are historical and superseded by the final verification record.

## Final Phase 1 verification (2026-11-11)

This final record combines the user's confirmed Cognito, REST and S3 upload results with the read-only AWS verification of deployment status and downstream processing. No new cloud operations were performed to finalize this documentation.

| Verification | Final result |
| --- | --- |
| CodePipeline | SUCCEEDED: `f220f2f0-64ff-4f4a-85b6-bc3d8ceb4206` |
| Application CloudFormation stack | UPDATE_COMPLETE: `aws-order-platform-dev` |
| Cognito authentication | PASS: user confirmed successful authentication |
| POST /orders | PASS: test order `1da44450-7525-4fc8-90ea-963a9f41443b` created |
| DynamoDB Streams processing | PASS: order is PROCESSED; processor logged `processOrder`, statusCode 200 |
| EventBridge → SQS → SNS | PASS: processor publication and notification success correlated by event ID; SNS publication acknowledged |
| EventBridge → AppSyncPublisher | PASS: correlated `appSyncUpdatePublished` success log |
| S3 presigned upload | PASS: user confirmed HTTP 200 |
| S3 download | NOT TESTED: intentionally skipped |
| Browser AppSync subscription delivery | NOT TESTED |
| SNS subscriber receipt | NOT TESTED |

Downstream evidence for order `1da44450-7525-4fc8-90ea-963a9f41443b` uses EventBridge event ID `8a12d6d5-0a89-16da-9ee4-f6b5adbe8995`. On 2026-11-11 at **20:53:47 UTC**, OrderProcessorFunction logged `orderEventPublished` and `processOrder` with statusCode 200; AppSyncPublisherFunction logged `appSyncUpdatePublished` at **20:53:47 UTC**. NotificationFunction began processing at **20:53:49 UTC** and logged `notificationPublished` at **20:53:51 UTC**, with SQS message ID `949569aa-bbf4-4746-8ed9-fbd88a6e1128`, receive count 1, and SNS acknowledgment ID `44522d96-c654-5adc-9245-4ef81e4b1b44`. Read-only resource inspection confirmed the EventBridge rule targets the notification queue and its Lambda mapping is Enabled. A consistent DynamoDB read confirmed PROCESSED status.

These observations verify processing of the fresh order, superseding the earlier replay-only and expired-token limitations for authentication, order processing and upload. Backend AppSync publication does not establish browser subscription delivery; SNS publication acknowledgment does not establish subscriber receipt. No successful download is claimed. Tokens, credentials and presigned URLs are excluded from this record.

Next planned phase: **Milestone 8 Phase 2 — Lambda versions, aliases, and CodeDeploy canary deployments with automatic rollback**. Phase 2 remains planned, requires separate review and authorization, and was not deployed as part of Phase 1 or this documentation update. No infrastructure was modified, pipeline executed, or deployment performed while finalizing these documents.

Completed 2026-11-11 using AWS profile order-platform, region us-east-1, account 839325698735.

## Source review and publication

Reviewed and committed 31 approved Milestone 7–8 files: application attachment source/tests, template/pom changes, buildspec.yml, ci/, cicd/, tests, documentation and ignore rules.

Source commit: **d60250718a5322af03ecc30646ccc90e148471d7** — Add Milestone 7 attachments and Milestone 8 gated CI/CD.

Pushed to zasel/aws-order-platform main. Remote main's commit matched the local SHA, and its content-addressed tree contained the required CI/CD and Milestone 7 files. No force push, history rewrite, credential URL or Git configuration change was used.

Before publication, the private audit scanned 92 candidate files and 70 unique blobs across both pre-existing history commits. It found no matches for AWS access keys, assigned AWS secret/session tokens, JWTs, private keys, GitHub tokens or presigned URLs. Candidate paths were checked for generated/sensitive files; uncommitted files contained no email-address literals. Environment-specific account IDs, ARNs, endpoints and sample order/version/event IDs were reviewed as non-secret identifiers. Synthetic test keys are clearly test-only.

.aws-sam token files, local dashboard config, .env, credentials, target, .m2, node_modules, build output and Python caches remain ignored and excluded from the pushed tree. No credential values were printed. This was pattern/path scanning plus manual review, not a guarantee against every unknown secret format.

Pre-push checks: **125 Maven tests passed, 12 Python tests passed, Phase 1 SAM lint passed, git diff --check passed** (Windows line-ending notices only). Post-deployment documentation is published in a separate follow-up commit; the source commit above remains the release-source record.

## Approved CloudFormation execution

Executed only change set milestone8-phase1-support for **aws-order-platform-dev-cicd** after explicit approval. The support stack reached **CREATE_COMPLETE** without CloudFormation deployment errors.

| Logical ID | Verification | Physical resource |
| --- | --- | --- |
| BuildLogGroup | CREATE_COMPLETE | /aws/codebuild/aws-order-platform-dev-cicd-build |
| BuildProject | CREATE_COMPLETE | aws-order-platform-dev-cicd-build |
| BuildRole | CREATE_COMPLETE | aws-order-platform-dev-cicd-BuildRole-lbro99zGi02S |
| CloudFormationReleaseRole | CREATE_COMPLETE | aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif |
| MavenReports | CREATE_COMPLETE | aws-order-platform-dev-cicd-maven-tests report group |
| OrderPipeline | CREATE_COMPLETE | aws-order-platform-dev-cicd |
| PipelineArtifacts | CREATE_COMPLETE | aws-order-platform-dev-cicd-839325698735-us-east-1-artifacts |
| PipelineArtifactsPolicy | CREATE_COMPLETE | policy on the pipeline artifact bucket |
| PipelineRole | CREATE_COMPLETE | aws-order-platform-dev-cicd-PipelineRole-xWbw8UMIyUQj |

All nine expected resources were individually verified CREATE_COMPLETE. No additional resource, alias, CodeDeploy application/group, alarm or application change set was created by the agent.

## Configuration verification

| Check | Result |
| --- | --- |
| Supplied GitHub connection | **PASS** — AVAILABLE, provider GitHub, expected ARN/account/us-east-1 |
| CodeBuild configuration | **PASS** — CODEPIPELINE source/artifacts, buildspec.yml, aws/codebuild/standard:7.0, BUILD_GENERAL1_SMALL, privileged=false, timeout 30 minutes, concurrency one |
| Java/build inputs | **PASS, configuration** — pushed buildspec specifies Java corretto17 and Python 3.12, tests/lint/build/package; no actual cloud build ran |
| Phase 1 mode | **PASS** — ALLOWED_DEPLOYMENT_STRATEGIES=None; target aws-order-platform-dev |
| Manual approvals | **PASS** — AuthorizeChangeSet then ApproveDeployment remain in order |
| CloudFormation actions | **PASS** — CHANGE_SET_REPLACE before the second gate; CHANGE_SET_EXECUTE after it |
| Push detection | **PASS** — DetectChanges=false, no pipeline trigger block; V2 / QUEUED |
| Narrow deployment IAM | **PASS, readback** — exact eight existing function ARNs; GetFunction/GetFunctionConfiguration/GetPolicy/UpdateFunctionCode and artifact reads only; no aliases, CodeDeploy, API writes or IAM/data administration |
| Existing application | **PASS** — UPDATE_COMPLETE, LastUpdatedTime remains 2026-11-11T14:22:39.423000Z, matching pre-execution baseline |

ReviewBuild authorizes only creation/replacement of an application change set. ReviewExactChanges authorizes execution of the prepared application change set. Neither gate was approved during this task. No application service-role association, runtime code, infrastructure or automatic trigger was changed.

## AWS-created initial execution — source failure, no deployment

**No StartPipelineExecution, RetryStageExecution or approval call was made by the agent.** Nevertheless AWS automatically created an initial execution as part of pipeline creation:

- Execution ID: **5b8c7668-e879-4a4e-a318-ce00262c4769**.
- Trigger type: **CreatePipeline**.
- Final status: **Failed**.
- Failed stage/action: Source / GitHubSource.
- Error code: JobFailed.
- Provider message: **[GitHub] No Branch [main] found for FullRepositoryName [zasel/aws-order-platform]**.
- BuildAndTest, AuthorizeChangeSet, PrepareChangeSet, ApproveDeployment and ExecuteApprovedChangeSet: **NotStarted**.

This is not a push-triggered or manually started execution. The initial-creation behavior was disclosed before approved stack execution; disabling push detection does not prevent this AWS-generated initial run. It failed before CodeBuild, either approval or any application change-set operation.

Local authenticated Git had just successfully pushed/read main, so the error is not evidence that the branch is absent from GitHub. The CodeConnections GitHub installation's repository visibility/authorization needs separate investigation; AVAILABLE alone did not prove source-repository access. No branch setting, connection authorization, role policy or infrastructure was changed to fix it, and no retry was attempted. **CI/CD infrastructure is deployed, but end-to-end source/build readiness is not yet verified.**

Do not retry or manually start a pipeline, approve a gate, modify installation access or deploy an application based on this record alone. Obtain explicit next-step authorization.

## Approved connection update and Source verification (2026-11-11)

Executed approved support-stack change set `milestone8-phase1-new-connection-20261111-163201`. The support stack reached **UPDATE_COMPLETE**. Only `OrderPipeline` and `PipelineRole` were modified in place; no resources were added, replaced or deleted.

- Source now uses `arn:aws:codeconnections:us-east-1:839325698735:connection/92d8c55a-8b39-4dc2-b3d6-e6cbecd4fecf` for `zasel/aws-order-platform`, branch `main`.
- PipelineRole permits `codeconnections:UseConnection` and `codestar-connections:UseConnection` on that exact new ARN; the old ARN is no longer in that statement.
- `DetectChanges=false`, no pipeline trigger configuration, and template `RestartExecutionOnUpdate=false` remain unchanged.
- Both manual approval stages remain present and enabled: `AuthorizeChangeSet` authorizes creation/replacement of an application change set; `ApproveDeployment` authorizes its execution.
- Application stack metadata, original template and resource summaries exactly matched the pre-update snapshot. Its status remains UPDATE_COMPLETE, with LastUpdatedTime 2026-11-11T14:22:39.423000Z.

After explicit authorization, started exactly one manual execution: **`7c5a8a32-17cf-4c79-bff8-86ae517ce50a`**. Source / GitHubSource **Succeeded**, retrieving main commit **`0453a680213de14ef781b5ad53dcd9fac9cc92aa`**. This proves the new connection can retrieve the private repository. At the verification snapshot, execution status was **InProgress**, current stage **BuildAndTest**, action **MavenAndSAM**. Build completion is not asserted by this Source-access test.

Neither approval was granted. No application change set was created or executed by the agent, no application deployment was performed, and no automatic trigger was enabled. Earlier restrictions and failure descriptions above are historical; this explicitly approved execution supersedes the earlier instruction not to start a run. Local evidence: `.aws-sam/m8-source-test-result.json` and `.aws-sam/m8-app-before-connection-update.json`. Documentation changes remain local; no commit or push was performed.

## SAM transform permission correction (2026-11-11)

Approval 1 for execution `7c5a8a32-17cf-4c79-bff8-86ae517ce50a` succeeded, but PrepareChangeSet failed because CloudFormationReleaseRole lacked `cloudformation:CreateChangeSet` on the AWS SAM transform. The generated application change set failed without execution. The second approval was not reached.

Following separate explicit approval, executed support change set `milestone8-sam-transform-permission-20261111-164529`. Support stack reached **UPDATE_COMPLETE**. Live IAM readback confirms an Allow for only `cloudformation:CreateChangeSet` on `arn:aws:cloudformation:us-east-1:aws:transform/Serverless-2016-10-31`. Existing Lambda/artifact permissions were preserved. The change set listed the release-role policy correction plus dependent in-place PipelineRole and OrderPipeline evaluations; no additions, replacements or deletions.

Both manual approvals remain enabled. Source `DetectChanges=false` and no pipeline trigger configuration remain unchanged. Application stack metadata, original template and resource summaries matched the pre-execution baseline exactly.

Started exactly one separately authorized new execution: **`ef8d3cdd-58ca-49cf-ac90-ae1f54700fa5`**. GitHub Source succeeded, retrieving main commit `0453a680213de14ef781b5ad53dcd9fac9cc92aa`. CodeBuild **SUCCEEDED**: `aws-order-platform-dev-cicd-build:550205de-59f9-4f05-a477-d2d3ab69ebec`. Pipeline is **InProgress**, waiting at **AuthorizeChangeSet / ReviewBuild**. Stopped at this first approval without granting it; PrepareChangeSet and subsequent stages have not started for this execution. This run therefore has not yet tested the corrected SAM transform permission during application change-set creation.

Final readback again confirmed the application stack metadata, template and resource summaries exactly match the baseline; status remains UPDATE_COMPLETE, LastUpdatedTime 2026-11-11T14:22:39.423000Z. No approval was granted to this new execution, and no application change set was executed. No commit or push was performed. Local evidence: `.aws-sam/m8-post-transform-actions.json` and `.aws-sam/m8-transform-app-baseline.json`.

## Approved Phase 1 application deployment attempt (2026-11-11)

Explicit Approval 2 was granted only to execution `ef8d3cdd-58ca-49cf-ac90-ae1f54700fa5` after confirming ReviewExactChanges was waiting, the application was UPDATE_COMPLETE, and change set suffix `3c1552b4-b7d3-431b-be11-adee1a6de246` was AVAILABLE with exactly the reviewed 13 modifications, no additions/deletions/definite replacements. The pipeline executed the change set; no new pipeline execution was started.

**Deployment failed; automatic rollback succeeded.** Application status is **UPDATE_ROLLBACK_COMPLETE** and pipeline status is **Failed**. Update started at 17:49:24 UTC, entered rollback at 17:49:29 UTC, and completed rollback at 17:49:34 UTC. All eight Lambda updates failed while resolving execution-role ARNs: the release role lacks `iam:GetRole` on the existing Lambda execution roles. The prior policy review omitted these dependency reads. Example exact service error:

```text
User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-GetRole-fhTcdTAPs1lW because no identity-based policy allows the iam:GetRole action
```

Other denied roles: CreateRole-9oJ6H11EpDdR, ProcessorRole-2kiAlV45JQYi, NotificationRole-89VjxX7pmZyt, ValidationRole-xCiVjWjpkd9E, PaymentRole-vwMBHTmEbIQM, AppSyncPublisherRole-9WVyQxXWm9tm, and AttachmentRole-zXiSi1NzvPzO (all prefixed aws-order-platform-dev-). No IAM correction, retry, new pipeline execution, or manual infrastructure modification was performed after this failure.

| Post-rollback check | Result |
| --- | --- |
| Eight Lambda functions | PASS: all Active / Successful, all live CodeSha256 values match original artifact bytes |
| Application template | PASS: original template restored exactly |
| DynamoDB stream | PASS configuration: enabled, NEW_IMAGE |
| Stream and SQS event-source mappings | PASS configuration: both Enabled |
| EventBridge dashboard and notification rules | PASS configuration: ENABLED, expected targets retained |
| Main queue and DLQ | PASS snapshot: zero visible, in-flight and delayed messages |
| AppSync | PASS configuration: API available with Cognito authentication; publishing target retained |
| Authenticated POST and GET /orders/{orderId} | BLOCKED: local REST access token expired; no fresh order submitted |
| Fresh PENDING-to-PROCESSED / EventBridge-to-SNS transaction | BLOCKED by REST token expiry; configuration checks are not end-to-end delivery proof |
| Authenticated AppSync / attachment endpoints | BLOCKED: dashboard ID token and REST token expired |
| Publisher/processor/notification logs | No events or detected runtime errors since deployment start; no evidence of interrupted publishing, but absence of traffic prevents proof of continuity |
| Existing Step Functions workflow | PASS: APPROVE simulation SUCCEEDED; existing order unchanged |

Workflow execution: `arn:aws:states:us-east-1:839325698735:execution:aws-order-platform-dev-order-workflow:m8-phase1-ef8d3cdd-rollback-approve`. No real payment calls or existing-order mutation occurred. No data-resource deployment events were observed. CloudFormation rollback is complete; it does not establish a successful Phase 1 application deployment. Milestone 8 Phase 1 application deployment remains incomplete.

Local sanitized evidence: `.aws-sam/m8-phase1-deployment-events.json`, `.aws-sam/m8-postrollback-health.json`, `.aws-sam/m8-postrollback-workflow.json`, `.aws-sam/m8-postrollback-logs.json`. Tokens, secrets and signed URLs were not printed or logged. Any further permissions correction or deployment attempt needs separate approval.

## Retry after dependency-read correction (2026-11-11)

Approved ReviewBuild only for execution `632ec93f-2cdb-4402-b9d6-75d1ddac157b`. Change set `pipeline-reviewed-aws-order-platform-dev` (suffix `3787ecf8-853e-49d1-b15a-37708fa1b3ed`) was created and inspected: the same 13 changes, no additions, deletions or definite replacements. After explicit Approval 2 for that execution, CloudFormation began the application update and rolled back to **UPDATE_ROLLBACK_COMPLETE**; pipeline ended **Failed**.

Exact failure causes were dependency ARN resolution on two existing resources:

- `OrderProcessorFunctionOrderInserted`: denied `dynamodb:DescribeTable` on `arn:aws:dynamodb:us-east-1:839325698735:table/aws-order-platform-dev-Orders` while resolving `StreamArn`.
- `NotificationFunctionNotificationMessages`: denied `sqs:GetQueueAttributes` on `arn:aws:sqs:us-east-1:839325698735:aws-order-platform-dev-notifications` while resolving the queue ARN.

These reads were not identified in the prior audit. No IAM permissions were added manually, and no retry or additional pipeline execution was started. All eight Lambda functions are Active / Successful after rollback and each live CodeSha256 matches its original deployment artifact. The original CloudFormation template is restored exactly; resource statuses naturally reflect the failed update and rollback. No DynamoDB/S3/KMS/Cognito data resource changes completed.

| Smoke check | Result |
| --- | --- |
| Authenticated REST POST/GET | Blocked: local access token is expired; no order submitted |
| DynamoDB stream / EventBridge / SNS transaction | Not end-to-end tested; no fresh order due expired token |
| Step Functions | Not run for this retry; prior rollback verification's simulated approval workflow succeeded without changing its order |
| AppSync / attachment | Blocked: local dashboard ID token and REST access token expired |
| Lambda health and rollback | Pass: all eight active, original code hashes restored |

No credentials were printed. No additional execution was started. The next correction needs exact `dynamodb:DescribeTable` on the Orders table and `sqs:GetQueueAttributes` on the main notification queue; audit further GetAtt/Ref-dependent reads before another retry. The existing unscopable `logs:DescribeLogGroups` uncertainty also remains. Local sanitized event evidence: `.aws-sam/m8-retry-deployment-events.json`.

## Retry after DynamoDB/SQS dependency reads (2026-11-11)

Execution `6c9814d8-d5c0-4545-a831-4cebbabefb92` passed ReviewBuild and the reviewed Approval 2 prechecks for change set suffix `99c334d6-e241-4adb-b8a3-9b6f959304be` (13 modifications, no additions/deletions/definite replacements). After approval, deployment failed and automatic rollback completed. Final application stack status: **UPDATE_ROLLBACK_COMPLETE**. Pipeline status: **Failed**.

The exact CloudFormation failure was:

```text
OrderWorkflow UPDATE_FAILED: Unable to retrieve Arn attribute for AWS::Logs::LogGroup, with error message Access denied for operation 'logs:DescribeLogGroups'.
```

This confirms the previously documented unscoped CloudWatch Logs read dependency when resolving the workflow log-group ARN. No wildcard permission was added. No other infrastructure or IAM policy was manually changed.

Rollback verification: original template restored exactly; all eight Lambda functions are Active / Successful and their live CodeSha256 hashes match the original artifacts. The functions briefly reported UPDATE_COMPLETE during the attempt, then rollback restored original code. No DynamoDB/S3/KMS/Cognito data resource was changed.

Authenticated smoke tests were blocked because `.aws-sam/access-token.txt` (access token) and `.aws-sam/dashboard-id-token.txt` (ID token) are both expired. No new order was created; REST processing, EventBridge/SNS, AppSync authenticated subscription/query, and attachments were not tested end-to-end. Step Functions was not run in this deployment attempt. Previously verified infrastructure configuration does not establish event-delivery success during the attempted update.

Local sanitized evidence: `.aws-sam/m8-retry3-final-events.json`. No token values were printed. Milestone 8 Phase 1 application deployment remains incomplete. A future attempt requires separately approved handling of the `logs:DescribeLogGroups` wildcard-resource limitation or a template change that avoids resolving the log-group ARN; neither was performed here.

## Successful application deployment after CloudWatch Logs correction (2026-11-11)

Used profile `order-platform`, region `us-east-1`, account `839325698735`. Read-only checks confirmed support stack `aws-order-platform-dev-cicd` was UPDATE_COMPLETE and CloudFormationReleaseRole's `CloudWatchLogGroupAttributeRead` policy allowed `logs:DescribeLogGroups` with `Resource: "*"`. No IAM permissions or infrastructure were manually modified during this retry.

Exactly one authorized pipeline execution was started: `f220f2f0-64ff-4f4a-85b6-bc3d8ceb4206`, source commit `0453a680213de14ef781b5ad53dcd9fac9cc92aa`. Source and CodeBuild succeeded: 125 Maven tests, zero failures/errors/skips; SAM lint, build, packaging and artifact upload succeeded. ReviewBuild was approved only after separate user authorization.

The generated Change Set was `arn:aws:cloudformation:us-east-1:839325698735:changeSet/pipeline-reviewed-aws-order-platform-dev/fcfe54ce-3a7b-4f29-9c6a-6fc35d1e86eb`. Before approving ReviewExactChanges, verified the gate belonged to this execution, Change Set status CREATE_COMPLETE / AVAILABLE, application stack UPDATE_ROLLBACK_COMPLETE, and exactly the previously reviewed 13 modifications: zero additions/deletions/definite replacements, one conditional replacement. Resource IDs, properties, actions and replacement classifications matched the prior Change Set suffix `99c334d6-e241-4adb-b8a3-9b6f959304be`.

Eight Lambda Code modifications and dependent EventBridge targets, workflow substitutions/role reference and API integrations were reviewed. `OrderWorkflowRole.Policies` was a non-replacing dynamic evaluation of existing validation/payment function ARN references. `AppSyncPublisherPermission.SourceArn` was the sole conditional replacement; no storage resource deletion or replacement was proposed.

After explicit user authorization, approved ReviewExactChanges for this execution and exact Change Set only, at **2026-11-11T20:46:25.203Z**. CloudFormation began the update at **20:46:29.190Z** and reached **UPDATE_COMPLETE at 20:46:47.470Z**. Pipeline final status: **Succeeded**. No rollback or deployment error occurred. All eight functions were verified **Active / Successful**: AppSyncPublisherFunction, AttachmentFunction, CreateOrderFunction, GetOrderFunction, NotificationFunction, OrderProcessorFunction, OrderValidationFunction and PaymentSimulationFunction.

| Post-deployment smoke check | Result |
| --- | --- |
| Step Functions | PASS: simulated APPROVE execution `m8-f220f2f0-postdeploy-approve` SUCCEEDED; no real payment |
| EventBridge fan-out | PASS: one replay for an existing processed sample order accepted, zero failed entries; event `fd89a29b-4bd0-6f59-a083-b669504e81f9` correlated in both downstream success logs |
| AppSync backend publication | PASS: `appSyncUpdatePublished` log for the replay event confirms IAM-authenticated publication |
| SQS / SNS notification | PASS: `notificationPublished` for the same event, acknowledged SNS message `9bea9e5c-3639-5995-9303-fd32e0f648db`; subscriber receipt was not checked |
| Existing sample order | PASS: strongly consistent DynamoDB before/after reads matched exactly |
| DynamoDB Streams configuration | PASS: enabled, NEW_IMAGE; processor mapping Enabled; notification SQS mapping Enabled |
| Fresh authenticated REST POST/GET and stream lifecycle | BLOCKED: local REST access token expired at 2026-11-11T14:44:15Z; no fresh order submitted |
| Authenticated AppSync query/subscription | BLOCKED: dashboard ID token expired at 2026-11-09T21:15:02Z; backend publication does not prove client subscription delivery |
| Attachment upload/download | BLOCKED: REST token expired; no attachment written or downloaded |

The EventBridge replay exercised existing processed-order fan-out, not fresh DynamoDB INSERT processing. Smoke tests did not change the sample order. No token, secret, signed URL or credential value was printed. No new pipeline execution, retry, manual infrastructure change, alias bootstrap or CodeDeploy operation was performed during the deployment continuation.

Sanitized local evidence: `.aws-sam/m8-final-verification.json`; preapproval resource/template baselines: `.aws-sam/m8-final-before-resources.json` and `.aws-sam/m8-final-before-template.json`. Documentation edits remain local; no commit or push was performed. Phase 1 application deployment is successful; the expired-token smoke checks remain unverified.

## Post-deployment authentication checkpoint (2026-11-11)

Rechecked execution `f220f2f0-64ff-4f4a-85b6-bc3d8ceb4206`: **PASS, Succeeded**. Rechecked application stack `aws-order-platform-dev`: **PASS, UPDATE_COMPLETE**. Read-only AWS checks used profile `order-platform` in `us-east-1` outside the execution sandbox.

The existing authentication flow is managed-login Authorization Code + PKCE S256. Both saved tokens remain expired: REST access token expired 2026-11-11T14:44:15Z; dashboard ID token expired 2026-11-09T21:15:02Z. No refresh-token file was found among the existing local authentication artifacts, and dashboard code intentionally retains only the ID token, discarding refresh tokens. No noninteractive renewal was available through the inspected flow. Interactive sign-in is required; stopped before order creation, replay, or attachment operations as requested.

| Requested verification in this continuation | Result |
| --- | --- |
| Pipeline Succeeded / application UPDATE_COMPLETE | PASS |
| Obtain valid Cognito tokens | BLOCKED: interactive managed-login sign-in required |
| Create exactly one test order through POST /orders | BLOCKED: no valid REST access token; no POST sent |
| GET /orders/{orderId} becomes PROCESSED through Streams | BLOCKED: no new test order |
| New-order EventBridge to SQS to SNS and AppSync publication | BLOCKED: no new test order; earlier replay success remains historical evidence |
| Attachment upload and download | BLOCKED: no valid REST access token; no file uploaded |

To resume, use the existing Postman OAuth 2.0 flow: Authorization Code (With PKCE), browser enabled, S256, fresh verifier/state, callback `https://oauth.pstmn.io/v1/browser-callback`, client ID `1lb9id499flrnghgg28nfr9ktr`, blank client secret, scope `openid email orders/read orders/write`, client authentication in body. Auth URL: `https://order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com/oauth2/authorize`; token URL: `https://order-platform-dev-839325698735.auth.us-east-1.amazoncognito.com/oauth2/token`. Choose Get New Access Token and sign in with the existing Cognito account. Save only the new access_token privately to ignored `.aws-sam/access-token.txt`; do not paste it into chat or enable token sharing/sync.

For the authenticated AppSync client check, sign in through the configured dashboard at `http://localhost:5173/` using Sign in securely. Privately save the session's ID token from browser sessionStorage key `order-dashboard-session` (JSON field `idToken`) to ignored `.aws-sam/dashboard-id-token.txt`. Dashboard tokens last 15 minutes; obtain both tokens immediately before resuming. These are separate public clients and token types; the dashboard ID token cannot authorize REST. No tokens or credential values were printed. No IAM/infrastructure change or additional pipeline execution occurred. Documentation updated locally only.

## Historical support-deployment evidence and limits

Ignored local evidence: .aws-sam/m8-precommit-audit.json, m8-pushed-source.json, m8-phase1-deployment-verification.json, m8-initial-execution-status.json and m8-pipeline-state.json. Reports contain identifiers/status and a sanitized provider error, not credentials.

No secret values or signed URLs were fetched/exposed. No application API request, order/attachment mutation, workflow start, alias bootstrap, CodeDeploy operation, trigger enablement, source retry or manual pipeline start was performed. The application snapshot comparison confirms this support deployment did not update aws-order-platform-dev.
