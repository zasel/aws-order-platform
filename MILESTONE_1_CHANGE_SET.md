# Milestone 1 — historical change-set summary

This file was added during the Git/documentation readiness review. It summarizes the existing initial-deployment record in DEPLOYMENT_PLAN.md; it is not a newly created change set or a fresh AWS verification.

Target: account 839325698735, profile order-platform, region us-east-1.

## Initial artifact stack

- Stack: aws-order-platform-dev-artifacts.
- Executed change set: initial-artifacts-utf8.
- Reviewed addition: DeploymentArtifacts, AWS::S3::Bucket; no modifications or deletions.
- Recorded result on 2026-11-08: CREATE_COMPLETE.
- The first initial-artifacts change set failed template parsing because of a UTF-8 byte-order mark. The template encoding was corrected before creating and reviewing initial-artifacts-utf8. No resources were provisioned by the failed change set.

## Initial application stack

- Stack: aws-order-platform-dev.
- Executed change set: samcli-deploy1794160488.
- Reviewed result: 12 expected additions, no modifications, replacements, or deletions.
- Recorded result on 2026-11-08: CREATE_COMPLETE.

| Logical ID | Type |
| --- | --- |
| OrdersTable | AWS::DynamoDB::Table |
| OrdersApi | AWS::ApiGatewayV2::Api |
| OrdersApiApiGatewayDefaultStage | AWS::ApiGatewayV2::Stage |
| CreateOrderFunction | AWS::Lambda::Function |
| GetOrderFunction | AWS::Lambda::Function |
| CreateOrderFunctionCreateOrderPermission | AWS::Lambda::Permission |
| GetOrderFunctionGetOrderPermission | AWS::Lambda::Permission |
| CreateRole | AWS::IAM::Role |
| GetRole | AWS::IAM::Role |
| ApiLogGroup | AWS::Logs::LogGroup |
| CreateLogGroup | AWS::Logs::LogGroup |
| GetLogGroup | AWS::Logs::LogGroup |

Milestone 1 implemented POST 201/PENDING with validation and UUIDs, GET/404, table-scoped read/write roles, JSON logging, JUnit tests, and SAM-managed resources. Its local verification had 24 passing tests, successful Maven/SAM builds, and valid SAM templates. API invocation was deliberately deferred during the initial deployment; later API/SLF4J smoke checks are recorded separately in DEPLOYMENT_PLAN.md. Subsequent milestones added authentication, streams, notifications, and an independent simulation workflow.

No AWS commands, resource changes, commits, or pushes were performed to create this historical summary. For the original deployment narrative and subsequent logging-fix deployment, see DEPLOYMENT_PLAN.md.
