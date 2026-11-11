# Milestone 8 — CI/CD and Lambda deployment strategies

Subsequent Phase 1 deployment: source commit d60250718a5322af03ecc30646ccc90e148471d7 is published and the approved nine-resource support stack reached CREATE_COMPLETE. See MILESTONE_8_PHASE_1_DEPLOYMENT.md for verification and the AWS-created initial Source failure. No manual pipeline start, retry, application deployment, alias bootstrap or CodeDeploy enablement occurred. The original generic future-phase design and initial local-only status below are retained for context.

## Status and approval boundary

Implemented locally on 2026-11-11. AWS profile for future approved operator commands: order-platform; region: us-east-1; application stack: aws-order-platform-dev.

**No AWS resources, GitHub connection, pipeline execution, artifact upload, change set or deployment was created by this milestone. No commit or push was performed.** The existing Milestone 7 work in the shared checkout was preserved. template.yaml and all application handlers are unchanged by Milestone 8. The source repository must receive a separately approved commit/push of the intended Milestones 7–8 files before a future GitHub pipeline can build them.

New local files:

- buildspec.yml: Java 17 Maven tests, Python release-safety tests, SAM lint/build/package, explicit release artifacts.
- cicd/pipeline.yaml: opt-in CodePipeline V2, CodeBuild, private versioned artifact bucket, reports/logs and scoped roles.
- cicd/deployment-role.yaml: opt-in code-only CloudFormation role and a mandatory permissions boundary for the application CodeDeploy role.
- ci/render_template.py: pure local strategy rendering; defaults to None, which leaves the base template unchanged.
- ci/prepare_release.py: read-only deployed-template guard; exports only known public stack parameters and preserves existing workflow/schema artifact locations.
- ci/finalize_artifact.py: artifact checksums and optional immutable rollback-bundle upload, used only by a future approved CodeBuild run.
- ci/review_strategies.py: offline SAM expansion audit of alias integration and rollback configuration.
- ci/tests/test_release.py and PipelineTemplateTest.java: safety/regression tests.

## CI/CD architecture

```mermaid
flowchart LR
  GH[Approved GitHub repository] --> CON[Existing approved CodeConnections ARN]
  CON --> SRC[Manual-start source action]
  SRC --> B[CodeBuild: guard, tests, lint, build, package]
  B --> AR[(Private versioned pipeline artifact bucket)]
  B --> PKG[(Existing deployment bucket: release packages and rollback bundles)]
  AR --> A1[Manual approval: authorize change-set creation]
  A1 --> CS[CloudFormation CHANGE_SET_REPLACE]
  CS --> A2[Manual approval: review exact changes]
  A2 --> EX[CloudFormation CHANGE_SET_EXECUTE]
  EX --> CF[Existing application stack]
  CF --> AL[GetOrder live alias / versions]
  CD[CodeDeploy] --> AL
  CW[Three CloudWatch alarms] --> CD
```

The pipeline template consumes an **existing AVAILABLE connection ARN**; it contains no AWS::CodeConnections::Connection or legacy connection resource. GitHub authorization/installation requires separate human approval. Restrict the installation to the intended repository. Source action provider retains the legacy name CodeStarSourceConnection; current and legacy UseConnection permissions are scoped to that one supplied ARN.

DetectChanges=false disables push-triggered execution. There is no webhook resource, EventBridge rule, scheduled build or pipeline trigger block. Pipeline mode is QUEUED to prevent concurrent executions from overwriting the same reviewed change-set name. RestartExecutionOnUpdate=false avoids intentionally restarting on template updates. AWS can start an initial source/build execution when a pipeline is first created; both manual gates still prevent any target change-set creation/execution until approved. No recurring build is configured.

Both optional infrastructure templates default to **false** (EnablePipeline / EnableDeploymentRole). With defaults they create no resources. A future deployment requires approved real parameters and explicitly enabling them. There is no new provisioned-concurrency setting, EC2 instance, NAT gateway, VPC endpoint, customer-managed KMS key, SNS notification topic/subscription or hosted frontend.

## Build and artifact workflow

CodeBuild uses aws/codebuild/standard:7.0, Java corretto17 and Python 3.12, small on-demand Linux compute, privileged mode false, 30-minute timeout, concurrency one. SAM 1.171.0 and cfn-lint 1.58.0 are pinned; review/update these deliberately rather than installing an unbounded latest toolchain. Maven dependencies remain pinned in pom.xml.

1. The read-only guard requires an existing stable target stack, us-east-1, and a full immutable Git revision. It compares original deployed SAM with the checkout before packaging. Data/role/API configuration changes, new/deleted application resources and unknown/secret parameters fail closed. This is a **code-release** pipeline, not a general infrastructure administrator.
2. Maven clean test, Python safety tests, offline expansion audit and SAM lint validation run. SAM builds all eight existing Java functions. Tests do not use local JWT files or real secrets.
3. sam package uploads content-addressed code to the existing deployment bucket under releases/{TargetStackName}/. Workflow ASL and GraphQL schema continue to reference their deployed artifacts; this pipeline does not silently change them. Existing business handlers, data resources and authentication remain intact.
4. CodeBuild output is an explicit allowlist: packaged.yaml, stack-configuration.json, review-summary.json and checksums.sha256. It never archives the whole checkout, .aws-sam token files, .env, dashboard config, node_modules or AWS credentials. GitHub CODE_ZIP source does not include untracked local files; no full-clone credential is passed into CodeBuild.
5. The release summary records source revision, target/strategy, a random release ID, previous code-artifact locations and previous read-alias configuration (public resource metadata only). A copy of the four-file rollback bundle is written to the existing deployment bucket under releases/{stack}/rollback/{releaseId}/ with IfNoneMatch=*; the build never overwrites an existing bundle. CodePipeline's short-lived source/build artifact bucket is not the sole rollback archive. Checksums detect corruption; they are not a code signature or proof against a compromised build role.
6. ReviewBuild manually authorizes creation of the target change set. PrepareChangeSet uses CHANGE_SET_REPLACE with a target-specific pipeline-reviewed-{stack} name and the reviewed CloudFormation service role. It does not execute.
7. ReviewExactChanges approves that exact change set. Reject unplanned resource changes, Lambda/API replacement, missing rollback target or data changes. ExecuteApprovedChangeSet uses CHANGE_SET_EXECUTE only after this gate.
8. After execution, an operator verifies stack status, alias target/routing, CodeDeploy status, authenticated REST behavior, AppSync and notifications. No automatic post-release traffic generator, test-user creation or secret retrieval is added.

The buildspec contains **no sam deploy, create-change-set or execute-change-set command**. BuildRole cannot call them even if build commands are altered. A pipeline approval is not an IAM security boundary for administrators: separately restrict human change-set execution/PassRole and approval permissions. Reviewers should have read-only artifact/change-set access and codepipeline:PutApprovalResult for this pipeline only; the build role does not approve its own release.

## Lambda strategies and SAM behavior

The read-only GetOrderFunction is the demonstration target. Other functions continue using their existing invocation targets; the stream worker, notification consumer, workflow tasks, AppSync publisher and attachment service are not traffic-shifted. Their future code releases still deploy all at once through normal CloudFormation code updates. The root Maven package is shared, so a future build can update code archives for all eight functions; this is a packaging effect, not Lambda/API replacement.

| Strategy variable | Behavior |
| --- | --- |
| None (default) | Render the current template with no alias, CodeDeploy or alarms added. Normal Lambda code updates remain all at once. Not selectable once a live alias has been adopted, because silently removing it is unsafe. |
| Bootstrap | Add AutoPublishAlias: live and AutoPublishAliasAllProperties: true to GetOrderFunction. SAM publishes a numbered immutable version and adds a stable alias. No DeploymentPreference yet. This establishes the initial known-good rollback version. |
| AllAtOnce | CodeDeploy shifts the live alias to a new version in one step, with deployment-time alarm/rollback support. This mode requires prior Bootstrap. |
| Canary10Percent5Minutes | Start 10% of live-alias traffic on the new version, wait five minutes, then shift the remaining 90%. Requires prior Bootstrap and a genuinely new version. |
| Linear10PercentEvery1Minute | Increase new-version traffic by ten percentage points each minute until full traffic. Requires prior Bootstrap and a genuinely new version. |

AutoPublishAlias produces AWS::Lambda::Version and AWS::Lambda::Alias. SAM rewires the generated GET API integration and invocation permission to the alias; invoking the unqualified function or $LATEST would bypass weighted routing. AutoPublishAliasAllProperties versions configuration changes too, although this pipeline deliberately rejects configuration changes. New code must use a new artifact URI; overwriting content at a fixed S3 URI can defeat version-change detection. SAM's packaging is content addressed.

DeploymentPreference produces a CodeDeploy application and deployment group and places CodeDeployLambdaAliasUpdate on the alias UpdatePolicy. SAM generates the Lambda AppSpec (function, alias, old/new versions); no EC2 CodeDeploy agent or appspec.yml script is needed. The renderer supplies a custom narrowly scoped CodeDeploy role, so SAM does not create its broad managed-policy default role.

**First adoption must use two separately approved releases:** Bootstrap and verify the alias, then make a reviewed new code revision and choose a shifting strategy. The release guard rejects Canary/Linear/CodeDeploy AllAtOnce without the prior live alias. Switching strategy without a new version does not demonstrate traffic shifting. The first bootstrap has no prior alias version for CodeDeploy to roll back to.

### Alarms and automatic rollback

Three 60-second alarms use threshold Sum >= 1, one datapoint:

- ReadAliasErrors: AWS/Lambda Errors for FunctionName and Resource=function:live.
- ReadAliasThrottles: AWS/Lambda Throttles for the same alias.
- ReadApi5xx: AWS/ApiGateway 5xx by existing ApiId. This catches handled HTTP 500 responses, which do **not** increment Lambda Errors. It covers all API routes and can abort a read-alias deployment because another route failed; this tradeoff avoids changing existing API stage/detailed-metric settings.

TreatMissingData=notBreaching avoids aborting an idle learning project, but it also means **no traffic is not a successful canary test**. Supply controlled authenticated read traffic during a future approved exercise. Weighted routing is probabilistic, especially at low volume. API Gateway metrics can lag and all-at-once deployments may finish before an alarm fires. No hooks are configured; optional pre/post-traffic hooks would need their own IAM and tests, and are not claimed as implemented.

Offline SAM expansion verifies AutoRollbackConfiguration.Enabled=true for DEPLOYMENT_FAILURE, DEPLOYMENT_STOP_ON_ALARM and DEPLOYMENT_STOP_ON_REQUEST and that all three alarms are attached. This proves template wiring, not an actual live rollback. After CodeDeploy has completed, a later alarm alone does not automatically execute a new rollback deployment in this design.

References: [SAM gradual deployments and first-deployment bootstrap](https://docs.aws.amazon.com/serverless-application-model/latest/developerguide/automating-updates-to-serverless-apps.html), [HTTP API metrics](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-metrics.html), [Lambda CodeDeploy deployments and rollback](https://docs.aws.amazon.com/codedeploy/latest/userguide/deployment-steps-lambda.html).

## IAM permissions and bootstrap order

| Role / boundary | Allowed scope |
| --- | --- |
| BuildRole | Read/write this pipeline's artifacts; package/rollback objects only under releases/{target-stack} in the existing deployment bucket; own log streams and explicit Maven report group; DescribeStacks/GetTemplate on the target stack. No IAM, Lambda deployment, change-set mutation, secret reads or attachment/data access. |
| PipelineRole | Use the one connection; read/write its artifact bucket; start/read the one build project; operate the target stack and exact pipeline-reviewed-{stack} change-set ARN; PassRole only the supplied CloudFormation role, only to CloudFormation. No ability to grant itself permissions or read secrets. |
| CloudFormationReleaseRole | Update code on existing target-stack Lambda names; publish/read versions and manage live alias/invocation permission only for GetOrderFunction; update the existing API integration; manage named read-alias alarms and target CodeDeploy application/groups; read deployment artifacts. No CreateFunction, unqualified DeleteFunction, function configuration update or data/secret/KMS/SQS/SNS permissions. |
| ReadDeploymentRole | Get/Update only the exact live read alias, read its provisioned-concurrency configuration and describe the three exact alarms. No invocation hooks, S3 reads or SNS publish. |
| ReadDeploymentBoundary | Companion-stack managed-policy ceiling restricts the CodeDeploy role to that application's read alias and alarm names even if someone edits its inline policy. CloudFormation may create the read-role prefix only if this boundary is attached; it cannot remove/change the boundary policy. |

CloudFormation's IAM role-management rights are restricted to {target-stack}-ReadDeploymentRole-* and do not permit changing existing application roles. Its iam:PassRole for that prefix is limited to codedeploy.amazonaws.com. Lambda DeleteFunction is allowed only on the qualified GetOrder version ARN pattern (for lifecycle/rollback), never the base function. API root delete is not granted; subresource updates are limited to the provided existing API ID. Default CodeDeploy deployment configs are read-only. Artifact reads include releases/{stack}/ plus the exact configured legacy code prefixes (defaults milestone-6 and milestone-7) and the existing {stack}/ workflow prefix in the deployment bucket. This permits the initial rollback and SAM's existing ASL/schema transformation without granting entire-bucket access. Confirm these prefixes against the currently approved deployed template before enabling the role; no legacy artifact writes or attachment-bucket access are granted.

The two permission-only/global CodeDeploy operations CreateCloudFormationDeployment and StopDeployment require Resource '*' because resource-level scoping is not supported; they are limited to us-east-1. All other application mutating permissions use target resource names/ARNs. This regional stop permission is a documented residual breadth, not AdministratorAccess. See [CodeDeploy service authorization](https://docs.aws.amazon.com/service-authorization/latest/reference/list_codedeploy.html).

Future approved setup order:

1. Approve the Git source revision/branch and a GitHub CodeConnections installation restricted to this repository. Creating/authorizing a connection is a separate approval; no connection is defined here.
2. Choose a globally unique PipelineArtifactBucketName. Supply that same planned name to deployment-role.yaml along with the existing deployment bucket, existing HTTP API ID and TargetStackName. Target names are capped at 32 characters to keep the scoped autogenerated function/role prefixes reliable.
3. Separately review/provision the optional companion role/boundary stack with EnableDeploymentRole=true and CAPABILITY_NAMED_IAM (the boundary policy has an explicit name). Its IAM S3 references can precede creation of the planned pipeline bucket. Do not delete the boundary while application CodeDeploy roles depend on it.
4. Separately review/provision the optional pipeline stack with EnablePipeline=true, exact connection/repository/branch/bucket/role parameters, and CAPABILITY_IAM. No live setup commands were executed in this task.
5. Start each intended execution manually. Choose None for ordinary code releases or Bootstrap before any traffic-shifting exercise. Use different separately approved application stacks for real staging/production; this milestone creates neither a production stack nor a second copy of paid data infrastructure.

Once a service role is associated with the application stack, later CloudFormation operations use it. Future infrastructure milestones need a separately reviewed appropriately scoped role; do not broaden this code-only role to AdministratorAccess to bypass the guard. The guard assumes the source toolchain is trusted; protected branches, restricted connection access, dependency review and human artifact review remain essential.

## Rollback runbook: CloudFormation versus CodeDeploy

| Situation | Correct response |
| --- | --- |
| Build/test/lint/guard failure | Pipeline fails before change-set creation. Do not approve a stale artifact. Existing application stays unchanged. |
| Unexpected change set | Reject ReviewExactChanges. No execution. Fix code/template in a new reviewed revision. Do not approve a function/API replacement or data deletion. |
| CodeDeploy alarm/failure during shift | CodeDeploy automatically rolls alias traffic back to the previous version; inspect its deployment ID/status and alarm evidence. CloudFormation's alias update fails and its stack update can roll back as well. |
| Other CloudFormation update failure | CloudFormation attempts to restore the previous stack resource properties/code references, reaching UPDATE_ROLLBACK_COMPLETE when successful. Diagnose UPDATE_ROLLBACK_FAILED before another release; any recovery command requires approval. |
| Bug found after successful deployment | A new explicitly approved release restores the last-known-good bundle/code and compatible strategy. This is a new deployment; an alarm after completion is not an automatic rollback trigger here. |
| Emergency manual alias intervention | First inspect/stop active CodeDeploy with rollback enabled under explicit incident approval; avoid racing its routing changes. Prefer the controlled release path, then reconcile any alias drift with CloudFormation before resuming CI. No emergency commands were run or preauthorized by this milestone. |

CodeDeploy rollback restores **traffic routing for the versioned read alias**, not all stack resources or other functions. CloudFormation rollback operates on the **stack update**, including code references for other functions, but is not a database transaction: it does not undo order writes, sent events, SNS messages, uploaded S3 objects or external side effects. Keep backward-compatible data/event contracts and never rely on rollback to reverse a payment or user upload.

Before every future exercise: record the known-good alias version and release ID, retain its code and approved template/configuration, confirm it works with current data and IAM, ensure no other update is active, then approve. Retained SAM versions/rollback bundles require a deliberate cleanup policy after the recovery window; do not delete an active or known-good version. Pipeline artifacts have a 30-day current/noncurrent lifecycle; permanent rollback bundles live in the existing deployment bucket until approved cleanup. No rollback storage cleanup is executed automatically by this code.

## Proposed CloudFormation changes (offline only)

Current default configuration: **zero additions/modifications/replacements/deletions to the application**. The root template is byte-identical to the Milestone 8 pre-edit snapshot. No actual change set exists.

| Optional future deployment | Proposed changes |
| --- | --- |
| pipeline.yaml, EnablePipeline=false | Zero resources created. |
| pipeline.yaml, EnablePipeline=true | **8 additions:** PipelineArtifacts (S3 bucket), PipelineArtifactsPolicy, BuildLogGroup, MavenReports, BuildRole, BuildProject, PipelineRole, OrderPipeline. No existing application resource changes from provisioning this stack. |
| deployment-role.yaml, EnableDeploymentRole=true | **2 additions:** CloudFormationReleaseRole and ReadDeploymentBoundary. Default false creates zero. No GitHub connection resource in either template. |
| Application Bootstrap | **2 additions:** GetOrderFunctionAliaslive and GetOrderFunctionVersion{hash}. Existing OrdersApi integration changes to the alias. Existing GetOrderFunctionGetOrderPermission target changes and therefore that invocation permission is recreated. No Lambda function or API resource replacement. |
| Application CodeDeploy mode, compared with unaliased baseline | **8 additions total:** alias/version above, ServerlessDeploymentApplication, GetOrderFunctionDeploymentGroup, ReadDeploymentRole and ReadAliasErrors/ReadAliasThrottles/ReadApi5xx. Same alias integration/permission changes. This direct first-use path is blocked by the guard; Bootstrap must occur first. |
| CodeDeploy mode after Bootstrap | Six new support resources (application/group/role/three alarms), plus a new version when code changes. Alias updates in place. The prior version logical resource may leave the stack when its hash changes; SAM retains old physical versions for recovery. Exact retained-version actions require future change-set review. |

SAM expansion verifies every existing Lambda Function resource definition is unchanged; only alias/version resources and the read API's invocation target are introduced. Future packaging of changed code can update Code for all eight existing functions. Existing Milestones 1–7 data/auth/stream/EventBridge/SQS/SNS/AppSync/Step Functions/attachment resources and routes are not redesigned. **No existing Lambda function or API replacement is proposed.** The invocation-permission recreation during first alias adoption is explicitly disclosed rather than described as zero replacements. No existing data-resource deletions are proposed. A future real change set is still required to establish exact actions, hash IDs and replacement flags.

## DVA-C02 exam takeaways

- CodePipeline orchestrates stages; CodeBuild runs buildspec commands; CodeDeploy shifts alias traffic; CloudFormation owns stack resources. They need distinct service roles.
- CodeConnections is GitHub source authorization; it is not a personal access token committed into a buildspec. DetectChanges controls source triggering, while manual approvals gate deployment.
- CHANGE_SET_REPLACE prepares/replaces a named change set; CHANGE_SET_EXECUTE applies it. A successful build or prepared change set is not a deployed release.
- Lambda versions are immutable snapshots; $LATEST is mutable. An alias is a stable pointer and can route weighted traffic between published versions. Callers must invoke the alias to participate.
- All-at-once has the fastest shift and largest immediate exposure; canary waits after a small initial share; linear adds equal shares at regular intervals. Percentages are probabilistic, not exact request counts.
- AutoPublishAlias publishes versions and manages the alias; DeploymentPreference adds CodeDeploy integration. Bootstrap is necessary before gradual deployment has a known-good version.
- Lambda invocation errors, throttles and API HTTP 5xx are different signals. A caught exception returning 500 can leave Lambda Errors at zero. Missing traffic/metrics is not proof of health.
- PreTraffic/PostTraffic hooks are optional validation Lambdas; they would report lifecycle status with PutLifecycleEventHookExecutionStatus. This implementation does not pretend to have hooks.
- CloudFormation rollback and CodeDeploy rollback have different scopes. Neither reverses durable business side effects. Idempotent consumers, conditional writes and backward compatibility remain necessary.
- Least privilege includes S3 prefixes, target stack/connection/project ARNs, service-scoped PassRole and permission boundaries. Checksums do not replace source authorization, signing or artifact trust.

## Estimated incremental costs

Public USD rates checked 2026-11-11; us-east-1 planning assumptions, excluding taxes, credits and the existing platform bill. **Local implementation costs $0 in new AWS resources** because nothing was provisioned. Defaults provision nothing even if these templates are later reviewed with enable=false.

- CodeBuild small Linux on-demand example rate: $0.005/build-minute. Four ten-minute builds/month would be about $0.20 before free allowances. No idle VM or reserved build fleet is configured. [AWS CodeBuild pricing](https://aws.amazon.com/codebuild/pricing/)
- CodePipeline V2: $0.002/action-execution-minute, with manual approvals excluded. Four runs totaling sixty billable action minutes would be about $0.12 before free allowances. The Execute action can include time waiting on CodeDeploy, so longer canaries/linear deployments increase pipeline action minutes. No V1 fixed-price pipeline is chosen. [AWS CodePipeline pricing](https://aws.amazon.com/codepipeline/pricing/)
- Three standard metric alarms are approximately $0.30/month before free-tier allowances. They are created only when opting into CodeDeploy, not in None/Bootstrap. No detailed per-route metrics, high-resolution metrics or synthetic scheduled traffic is enabled. [CloudWatch pricing](https://aws.amazon.com/cloudwatch/pricing/)
- S3 pipeline artifacts, versioned/noncurrent bytes, deployment packages, rollback archives, requests and CloudWatch logs are usage based. Source artifacts can expire after 30 days and noncurrent versions after another 30; retained buckets/archives can continue billing after stack deletion. IAM roles/boundary do not require a compute instance. Lambda version code storage counts toward service quotas; actual test traffic is billed normally.
- CodeDeploy uses Lambda's traffic control, with no dedicated EC2 agent/host in this design. Verify the current compute-platform rates when enabling it; this small estimate covers build/pipeline/alarm usage, not every possible deployment-related charge. [CodeDeploy pricing](https://aws.amazon.com/codedeploy/pricing/)

The illustrative small usage scenario is roughly **$0.62/month plus storage/log/request/test traffic** before free allowances and any other applicable service charges. This is a planning example, not a bill estimate or cap. Canary execution frequency and duration, artifact retention, cold builds and account-wide free-tier use matter. No SNS subscriptions, new KMS/Secrets Manager resources or frontend hosting costs are added by Milestone 8.

## Validation and live-test limitations

Completed local validation:

| Check | Result |
| --- | --- |
| Maven clean test, then final template-contract rerun | **125 tests passed**, zero failures/errors/skips; includes all Milestones 1–7 regression tests |
| Python unittest release safety | **9 passed** |
| SAM build, generated Canary10Percent5Minutes template | **Succeeded**, all eight Java 17 functions built under .aws-sam/m8-build |
| SAM validate --lint | **Passed** for the root application, optional pipeline/role templates, Bootstrap, AllAtOnce, Canary10Percent5Minutes and Linear10PercentEvery1Minute; companion role revalidated after the final legacy-prefix refinement |
| Offline expansion of all five modes | **Passed**: None unchanged; alias integration verified; three alarms and generated automatic rollback events verified for all CodeDeploy modes; no existing Lambda function definition changes |
| Root template preservation | SHA-256 matches the pre-Milestone-8 snapshot exactly |
| git diff --check | Passed (Windows line-ending notices only) |

Tests cover opt-in/manual gates, build isolation/artifact allowlist, permissions boundary, bootstrap/alias-removal guard, rejection of data/configuration changes, alias integration, alarm wiring and generated automatic rollback. Maven regression tests include all prior milestones. Offline translator output includes informational unpublished-metrics/feature-toggle notices; checks and lint completed successfully. Existing Java compilation notices about the AppSync signer's deprecated API and Mockito generic test calls are unchanged and did not fail the build.

No GitHub connection authentication, real CodeBuild build, IAM evaluation, manual approval, CloudFormation change set, version publication, weighted live invocation, alarm firing or rollback was run in AWS. Those require separate infrastructure and test-traffic approval. Lint/build/translation success does not establish live IAM behavior or rollback success. Do not infer that a production deployment has been approved from the existence of this plan.

After separate infrastructure approval, an operator can choose a strategy in the CodePipeline console or a current AWS CLI v2. For example, the following is **future execution only, not performed or approved now**:

```powershell
aws codepipeline start-pipeline-execution --name <approved-pipeline-name> --variables name=DeploymentStrategy,value=Bootstrap --profile order-platform --region us-east-1
```

Verify Bootstrap and record the actual live version before requesting a separate new-code Canary/Linear/AllAtOnce execution. The local installed legacy CLI may not support newer pipeline variables or connection APIs; use a current CLI/console in that future exercise. Current local validation uses the workspace Python/SAM tooling and never launches a pipeline.
