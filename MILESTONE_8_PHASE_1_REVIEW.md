# Milestone 8 Phase 1 — CI/CD infrastructure review

This initial no-connection review is historical. The user subsequently supplied an AVAILABLE connection and authorized a support-only preview. See [MILESTONE_8_PHASE_1_CHANGE_SET.md](MILESTONE_8_PHASE_1_CHANGE_SET.md): a narrowed standalone Phase 1 template now proposes nine additions, with no application/alias/CodeDeploy changes; the change set remains unexecuted.

Reviewed 2026-11-11 in C:\Projects\aws-order-platform. AWS profile order-platform; region us-east-1; verified account 839325698735.

## Decision: prerequisites not satisfied; no change set created

The read-only CodeConnections ListConnections call returned **zero connections** in this account/region. Consequently there is no existing AVAILABLE GitHub connection to supply to the pipeline. No connection was created or authorized. As requested, work stopped before any CloudFormation change-set creation or infrastructure provisioning. No application-stack update, alias bootstrap, CodeDeploy enablement, pipeline execution, artifact upload, commit or push occurred.

The installed AWS CLI predates some connection APIs, so the current workspace boto3 CodeConnections client was used. ListConnections pagination was handled explicitly with NextToken; no connections were omitted by relying on the missing SDK paginator.

## Template review

Inspected cicd/pipeline.yaml, cicd/deployment-role.yaml, buildspec.yml and the Milestone 8 plan.

| Item | Finding |
| --- | --- |
| Existing AVAILABLE connection | **BLOCKED**: none exists in us-east-1. Template accepts an existing ARN only and contains no connection resource. Provider/repository authorization cannot be verified without one. |
| Push detection | **PASS, static review**: source DetectChanges='false'; no trigger block, webhook or EventBridge/scheduled rule. |
| Opt-in infrastructure | EnablePipeline and EnableDeploymentRole both default false; their resource conditions prevent provisioning until explicitly enabled. |
| Build | Java 17, on-demand small Linux CodeBuild, privileged mode false, one concurrent build, 30-minute timeout; Maven tests, SAM lint/build/package and release guard. |
| Change-set deployment | PrepareChangeSet uses CHANGE_SET_REPLACE; ExecuteApprovedChangeSet uses CHANGE_SET_EXECUTE. No direct deployment command in CodeBuild. |
| Approval order | ReviewBuild before change-set creation; ReviewExactChanges before execution. QUEUED executions keep the fixed target change-set name serialized. |
| Initial execution caveat | Creating a future pipeline can start initial source/build work even with push detection disabled. Neither approval is bypassed, so it cannot create/apply a target change set through this declared path without human approvals. |
| Phase 1 application impact | Support templates do not deploy the application, aliases or CodeDeploy resources. DeploymentStrategy defaults None. Future strategy changes are a separate approved phase. |

### Exactly what the approvals authorize

1. **AuthorizeChangeSet / ReviewBuild:** approves the source revision and built artifact (template, parameters, review summary and checksums), authorizing the following CloudFormation action to **create/replace the named application change set**. It does not authorize execution or change running application resources.
2. **ApproveDeployment / ReviewExactChanges:** approves the **actual CloudFormation resource actions in that exact prepared change set**, authorizing its execution against the target stack. Reject unexpected replacement/deletion, data changes or an untested rollback target. This is the gate before application deployment.

The support-stack change set requested in this Phase 1 task would itself also remain unexecuted pending approval; it is distinct from those future application change sets.

## IAM assessment

- **BuildRole:** artifacts limited to the pipeline bucket and releases/{target-stack} in the existing deployment bucket; own log streams/report group; target-stack DescribeStacks/GetTemplate only. No change-set creation/execution, PassRole, secret-value reads or Lambda deployment permission. Altering build commands alone cannot grant it deployment rights.
- **PipelineRole:** one connection ARN, one build project, its artifact bucket, the target stack and exact pipeline-reviewed-{target-stack} change-set ARN. PassRole is limited to the supplied CloudFormation execution role and cloudformation.amazonaws.com. No automatic approval permission. Repository access should also be restricted at the GitHub app installation, since connection access is scoped by ARN rather than a repository condition in this IAM policy.
- **CloudFormationReleaseRole:** code updates for existing target-stack functions; alias/version/invoke-permission administration limited to GetOrder; API operations limited to the supplied existing HTTP API ID; named alarms and target CodeDeploy resources only. No CreateFunction, unqualified function deletion, function-configuration update, DynamoDB/KMS/Secrets Manager/SQS/SNS data rights. Legacy artifact prefixes are read-only for initial rollback and existing schema/workflow transformation.
- **IAM delegation controls:** only the target ReadDeploymentRole name prefix can be created/managed, creation requires the named permissions boundary, and PassRole to that role is restricted to CodeDeploy. The separate boundary cannot be changed/removed by the application CloudFormation role.
- **Residual breadth:** CodeDeploy CreateCloudFormationDeployment and StopDeployment use Resource '*' with an us-east-1 condition because those actions do not support resource-level scoping. The API service role can update subresources of the specified API and the code role can update any matching target-stack function. The boundary/role prefix assumptions must be checked against actual chosen stack/function names.
- **Phase 1 consideration:** the companion execution role already contains future alias/CodeDeploy permissions. Provisioning it does not enable either feature, but those permissions are broader than a Phase-1-only None release needs. They should be explicitly accepted, deferred or narrowed in a subsequent approved support-stack review; they were not silently provisioned here.

These are static policy findings, not live IAM-policy simulation or CodeBuild/CloudFormation execution tests. Human permissions must separately restrict pipeline editing, direct stack execution, PassRole and codepipeline:PutApprovalResult. An administrator or another sufficiently privileged principal can bypass/change a pipeline; manual approvals are gates in this pipeline's normal execution path, not an account-wide denial of direct deployments.

## Required parameters and prerequisites

For cicd/pipeline.yaml:

| Parameter | Required input/status |
| --- | --- |
| EnablePipeline | Explicit true only after approval; default false. |
| ConnectionArn | **Missing:** approved GitHub connection in us-east-1, status AVAILABLE. |
| FullRepositoryId | Confirm owner/repository and GitHub installation access; no repository value selected in this review. |
| BranchName | Local branch and template default are main; confirm the intended remote branch. |
| TargetStackName | aws-order-platform-dev; template default. This task does not modify it. |
| DeploymentBucket | Existing application deployment-artifact bucket, not the attachment bucket; verify the exact value before a future change set. |
| PipelineArtifactBucketName | Choose a new globally unique name; match the companion role's PipelineArtifactBucket parameter. |
| CloudFormationExecutionRoleArn | Supply an existing reviewed role, or separately approve/provision the companion role first. Existence/trust/policy were not checked in AWS after the connection blocker. |

For cicd/deployment-role.yaml, also supply EnableDeploymentRole, TargetHttpApiId and PipelineArtifactBucket, and confirm the legacy artifact prefixes (defaults milestone-6 / milestone-7 plus target-stack prefix). Its named boundary requires CAPABILITY_NAMED_IAM when eventually provisioned. The pipeline template needs CAPABILITY_IAM. Agree separate support/companion stack names before creating previews; none was chosen or created here.

Source prerequisite: buildspec.yml, ci/, cicd/ and Milestone 7 implementation files currently have local uncommitted/untracked changes. A GitHub source action will not receive those until a separately approved commit/push is completed. No Git operation that changes history or publishes code was performed.

Also required: designated human approvers with read access to build artifacts and target change sets; protected/reviewed source branch; matching existing HTTP API ID and artifact prefixes; artifact retention/cleanup decisions; a current AWS CLI or console for newer connection/pipeline APIs. No Lambda Bootstrap or CodeDeploy resources are prerequisites for Phase 1.

## Proposed support resources (not CloudFormation-generated actions)

No actual change set exists, so exact live create/update/replacement flags have not been computed. For entirely new support stacks with opt-in enabled, the templates propose:

| Template | Additions |
| --- | --- |
| pipeline.yaml | PipelineArtifacts (S3), PipelineArtifactsPolicy, BuildLogGroup, MavenReports, BuildRole, BuildProject, PipelineRole, OrderPipeline — **8 additions** |
| deployment-role.yaml, if required separately | CloudFormationReleaseRole and ReadDeploymentBoundary — **2 additions** |

No modifications, replacements or deletions of existing resources are proposed for those new support stacks. No connection, application Lambda/API, alias, version, CodeDeploy application/group or traffic alarm is provisioned by these Phase 1 support templates. Existing support-stack/name conflicts have not been checked after the blocker; a future real change set must verify them before claiming exact actions. The current repository design uses two optional templates, not an already-provisioned single combined support stack.

## Costs and idle behavior

Phase 1 has no CodeDeploy traffic alarms, so the earlier illustrative $0.30/month alarm cost is **not included** here.

- CodeBuild small on-demand example rate: $0.005/build-minute. Four ten-minute builds are approximately $0.20 before free allowances. No reserved fleet or idle VM is configured, so an idle project has no build-compute charge. [CodeBuild pricing](https://aws.amazon.com/codebuild/pricing/)
- CodePipeline V2 is $0.002/action-execution-minute; manual approvals are excluded. Sixty billable action minutes per month are approximately $0.12 before allowances. An idle V2 pipeline has no action-minute charge; initial source/build execution can still consume minutes after future provisioning. [CodePipeline pricing](https://aws.amazon.com/codepipeline/pricing/)
- Phase 1 illustrative active usage: **about $0.32/month plus S3, request, transfer and log costs**, excluding taxes, credits, existing-platform charges and third-party charges. It is not a cap or account-specific estimate.
- S3 current/noncurrent artifacts and stored CloudWatch logs can incur charges while the pipeline is idle. IAM roles/boundary do not provision compute. Buckets/policies are retained on stack deletion, and rollback archives remain in the existing deployment bucket until approved cleanup. No new customer-managed KMS key, secret, NAT gateway, scheduled workload or frontend hosting is added.

No new infrastructure was provisioned in this review, so it introduced no new running CI/CD resource charges. Existing Milestones 1–7 resource costs are unaffected.

## Next approval needed

First authorize/establish a GitHub CodeConnections connection for the intended repository and supply its AVAILABLE ARN. Then confirm repository/branch, approved source commit, support-stack names, unique artifact bucket and execution-role setup. Re-run preflight and create only the approved support-stack change set at that point. **Do not create a connection, execute a change set, modify aws-order-platform-dev, bootstrap aliases or enable CodeDeploy based on this review alone.**
