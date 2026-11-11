# Milestone 8 Phase 1 — source publication and support deployment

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

## Evidence and limits

Ignored local evidence: .aws-sam/m8-precommit-audit.json, m8-pushed-source.json, m8-phase1-deployment-verification.json, m8-initial-execution-status.json and m8-pipeline-state.json. Reports contain identifiers/status and a sanitized provider error, not credentials.

No secret values or signed URLs were fetched/exposed. No application API request, order/attachment mutation, workflow start, alias bootstrap, CodeDeploy operation, trigger enablement, source retry or manual pipeline start was performed. The application snapshot comparison confirms this support deployment did not update aws-order-platform-dev.
