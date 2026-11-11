# Milestone 8 Phase 1 support-stack change set

Prepared 2026-11-11 in account 839325698735, profile order-platform, region us-east-1.

- Support stack: **aws-order-platform-dev-cicd**.
- Change set: **milestone8-phase1-support**.
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/milestone8-phase1-support/81034625-e4e5-446d-86df-7d64417790ea.
- Initial review status: CREATE_COMPLETE / AVAILABLE. Executed after explicit approval on 2026-11-11; support stack reached CREATE_COMPLETE. See MILESTONE_8_PHASE_1_DEPLOYMENT.md for verification and the AWS-created initial Source failure.
- New stack shell: REVIEW_IN_PROGRESS, expected for an unexecuted CREATE change set; no support resources exist yet.
- Existing application aws-order-platform-dev remains UPDATE_COMPLETE with unchanged LastUpdatedTime 2026-11-11T14:22:39.423000Z. It was read, not updated.

## Connection and repository verification

The exact supplied connection arn:aws:codeconnections:us-east-1:839325698735:connection/600c121a-23ef-49ae-9566-74921c668309 is AVAILABLE, named aws-order-platform-github, provider GitHub, owned by account 839325698735.

Noninteractive authenticated local Git access to https://github.com/zasel/aws-order-platform.git successfully read refs/heads/main at **5265644d9e45a4da3365971d67774013186de4a2**. Anonymous GitHub API access returned 404; local authenticated Git is the evidence of repository access, not anonymous visibility. No credentials were printed or embedded in the URL. A Python TLS trust-store problem was bypassed by using normal Windows/Git trust, without disabling certificate verification.

**Verification boundary:** AVAILABLE confirms AWS provider authorization, and local Git confirms repository/branch access using local Git authentication. The public CodeConnections API does not provide a read-only test of this connection's GitHub installation access to an arbitrary source repository. No source action was executed because the support stack must remain unexecuted. Confirm the GitHub app installation includes zasel/aws-order-platform before approval/execution; the eventual source action is the end-to-end proof. No new connection, repository link, webhook or installation was created here.

## Phase 1-specific IAM narrowing

A new standalone **cicd/phase1.yaml** composes the eight pipeline resources plus a substantially narrower CloudFormationReleaseRole. cicd/render_phase1.py reproduces it from the generic pipeline definition. The broader future-phase deployment-role.yaml is **not part of this change set**.

- CloudFormationReleaseRole: only GetFunction/GetFunctionConfiguration/GetPolicy/UpdateFunctionCode on the **exact eight existing unqualified function ARNs** read from the application stack; read-only artifact access to the pipeline bucket and approved deployment/legacy prefixes. No wildcard function ARN, CreateFunction, DeleteFunction, version/alias APIs, CodeDeploy, API writes, IAM administration, alarms, data-service or secret permissions.
- PipelineRole: one supplied connection ARN, one build project, its artifact bucket, exact target stack/change-set names; PassRole only the internal CloudFormationReleaseRole, only to cloudformation.amazonaws.com.
- BuildRole: target-stack DescribeStacks/GetTemplate, its artifact bucket, new deployment release-prefix writes, own log streams and Maven report group. It cannot deploy, create/execute a change set, approve a stage or read secret values.
- CodeBuild sets ALLOWED_DEPLOYMENT_STRATEGIES=None; the release guard rejects Bootstrap/canary/linear/CodeDeploy modes in this phase. The deployment role also lacks the APIs needed to apply them even if the guard were edited. Pipeline strategy defaults None.
- No permissions boundary resource is needed in Phase 1 because this role cannot create or modify any application IAM role. The future CodeDeploy boundary design remains local and unprovisioned.

Existing application Lambda execution roles are unchanged. No alias, version, CodeDeploy application/group, traffic alarm or API resource is added or modified by this support stack. A later application deployment remains a separate change set with its own approvals. IAM correctness for a real cloud build/deployment has not been exercised yet.

## Trigger and approval verification

- Source repository zasel/aws-order-platform, branch main, CODE_ZIP, DetectChanges='false'. No webhook, schedule, trigger block or EventBridge source rule.
- Both manual stages remain enabled and in the same order:
  1. AuthorizeChangeSet / ReviewBuild approves source/artifact review and **authorizes only creation/replacement of the application's change set**.
  2. ApproveDeployment / ReviewExactChanges approves the **actual prepared resource changes and authorizes their execution**.
- Prepare action is CHANGE_SET_REPLACE; final action is CHANGE_SET_EXECUTE. CodeBuild never executes a deployment command. Execution mode QUEUED prevents racing the fixed application change-set name.
- Creating a future pipeline can launch an initial source/build automatically; it still stops at the first approval before application change-set creation. Git pushes do not trigger executions. Normal pipeline deployment cannot bypass either approval; administrators with separate permissions can change/bypass the pipeline, so human IAM must remain restricted.
- The support-stack CREATE change set itself is not executed and does not change the application service-role association.

## Exact proposed changes

| Action | Logical ID | Resource type | Replacement |
| --- | --- | --- | --- |
| Add | BuildLogGroup | AWS::Logs::LogGroup | N/A |
| Add | BuildProject | AWS::CodeBuild::Project | N/A |
| Add | BuildRole | AWS::IAM::Role | N/A |
| Add | CloudFormationReleaseRole | AWS::IAM::Role | N/A |
| Add | MavenReports | AWS::CodeBuild::ReportGroup | N/A |
| Add | OrderPipeline | AWS::CodePipeline::Pipeline | N/A |
| Add | PipelineArtifactsPolicy | AWS::S3::BucketPolicy | N/A |
| Add | PipelineArtifacts | AWS::S3::Bucket | N/A |
| Add | PipelineRole | AWS::IAM::Role | N/A |

**Totals: 9 additions, 0 modifications, 0 replacements, 0 deletions.** No application changes appear in this support-stack change set.

Inputs: EnablePipeline=true; supplied connection ARN; repository zasel/aws-order-platform; branch main; TargetStackName=aws-order-platform-dev; existing deployment bucket aws-order-platform-dev-artifac-deploymentartifacts-whqgbpkrxwaj; planned private/versioned artifact bucket **aws-order-platform-dev-cicd-839325698735-us-east-1-artifacts**; exact eight existing function ARNs. No credential values are parameters. The planned bucket was not accessible/existing from this account during preflight; global name availability is not guaranteed until execution. No bucket was created or reserved by the preview.

## Files that still need an approved commit/push

Remote main is still at 5265644d9e45a4da3365971d67774013186de4a2. The following CI/CD work is local and not available to a GitHub source build:

- buildspec.yml.
- ci/__init__.py, render_template.py, prepare_release.py, finalize_artifact.py, review_strategies.py.
- ci/tests/test_release.py and test_phase1.py.
- cicd/pipeline.yaml, deployment-role.yaml, render_phase1.py and phase1.yaml.
- src/test/java/com/example/orders/PipelineTemplateTest.java.
- .gitignore, README.md, MILESTONE_8_PLAN.md, MILESTONE_8_PHASE_1_REVIEW.md and this review record.

Also reconcile/commit the existing local Milestone 7 implementation in the same reviewed source history: pom.xml, template.yaml, AuthenticationTemplateTest.java, AttachmentHandler/Secret/Storage/Tokens, S3AttachmentStorage, attachment tests/template tests and Milestone 7 documentation. Without the deployed Milestone 7 resource definitions, the release guard rejects the stale GitHub template rather than deleting application resources. A source build can fail earlier if the remote revision lacks buildspec/ci files.

Do not add .aws-sam, tokens, local dashboard config, .env or credentials. No commit or push was authorized/performed in this task. Git ignores Python caches; private local files were not copied into the CloudFormation template or artifact.

## Validation and costs

- cicd/phase1.yaml passed SAM lint validation.
- **12 Python tests passed** (nine existing release-safety plus three Phase 1 contracts).
- git diff --check passed; line-ending notices only.
- Actual CloudFormation change-set readback confirmed exactly the nine Add actions and AVAILABLE status.
- Application status and last-update timestamp match the preflight snapshot.
- No CodeBuild run, source action, artifact upload, alias bootstrap, application change set, production deployment or CodeDeploy execution was performed. CloudFormation accepted the template body directly; no new deployment bucket was needed to create this preview.

Incremental cost if later executed: on-demand CodeBuild small at approximately $0.005/build-minute and CodePipeline V2 at $0.002/action-execution-minute; manual approval waiting is excluded. Four ten-minute builds plus sixty pipeline action minutes illustrate **$0.32/month plus S3, requests, transfer and logs**, before free allowances/credits/tax. Sources: [CodeBuild pricing](https://aws.amazon.com/codebuild/pricing/), [CodePipeline pricing](https://aws.amazon.com/codepipeline/pricing/).

There is no idle build VM, V1 pipeline fixed monthly fee, reserved fleet, alias/CodeDeploy alarm charge, new CMK/secret, NAT gateway or frontend hosting in Phase 1. Stored S3 current/noncurrent artifacts and CloudWatch logs can bill while idle. Artifact bucket and policy are retained on stack deletion; default lifecycle bounds current and noncurrent pipeline artifacts at 30 days each, but deployment rollback bundles in the existing bucket require separate cleanup. No support resources were provisioned yet, so this change-set review created no running CI/CD charges.

## Approval boundary

**Do not execute milestone8-phase1-support until explicitly approved.** Resolve the GitHub source commit/push and installation-access checks before relying on the future build. Executing this support-stack change set would create the pipeline and can start initial source/build work, but not authorize either application approval stage. The existing aws-order-platform-dev stack, aliases and CodeDeploy were not modified.
