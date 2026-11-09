# Milestone 5 change set review

Created 2026-11-09 for account 839325698735, profile order-platform, region us-east-1.

- Stack: aws-order-platform-dev
- Change set: samcli-deploy1794251983
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/samcli-deploy1794251983/f8e1e3d2-76b9-4f9f-a2e6-03a295a9e4dc
- Initially reviewed with status CREATE_COMPLETE / AVAILABLE. Executed after explicit approval on 2026-11-09; stack reached UPDATE_COMPLETE.
- CognitoDomainPrefix remains order-platform-dev. See MILESTONE_5_DEPLOYMENT.md for resource and execution verification.

## Pre-creation verification

1. Source and built templates specify STANDARD. The actual proposed processed template also specifies StateMachineType STANDARD.
2. The referenced ASL has Task, Choice, Succeed, and Fail state types, with bounded Retry and Catch fields on both Tasks. Retry/Catch are Task error-handling fields, not separate state types. Readback of the uploaded ASL artifact matched the verified local definition exactly.
3. OrderWorkflowRole permits lambda:InvokeFunction only on OrderValidationFunction.Arn and PaymentSimulationFunction.Arn. It has no wildcard function invocation or StartExecution permission. The states.amazonaws.com trust policy is restricted to this account and the named workflow ARN.
4. ValidationRole has only dynamodb:GetItem on OrdersTable.Arn and writes to its own log streams. PaymentRole has only own-log permissions. The payment handler has no SDK/network/provider calls; validation only reads the existing order.
5. Each new log group retains 14 days. Workflow logging is ERROR with IncludeExecutionData false. Lambda and workflow log writes are scoped to their groups. The required eight CloudWatch Logs delivery/describe/resource-policy APIs use Resource '*', as required by AWS resource-scoping support.
6. Before creation, compared the deployed processed template with an offline transformation of Milestone 5. All existing functional resource definitions matched, excluding changed shared Lambda code archives and nonfunctional SamResourceId metadata in the local translator. After creation, compared both actual CloudFormation processed templates with metadata preserved: only the four existing Lambda Code properties differ. OrdersApi is identical; table/stream, event mappings, EventBridge, SQS, SNS, Cognito, existing roles, and existing logs are unchanged.
7. PaymentSimulationHandler is pure deterministic Java simulation for approval/decline/transient/permanent errors. No financial provider, charge, external payment API, or payment credential is configured or called.
8. No Events property or automatic trigger is configured on the state machine/new Lambdas. No starter Lambda, new EventBridge rule, API workflow route, or schedule is added. Existing pipeline resources are unchanged and do not reference the workflow. Executions require an explicit IAM-authorized start after separate approval.

## Exact CloudFormation resource changes

| Action | Logical resource | Resource type | Details | Replacement |
| --- | --- | --- | --- | --- |
| Add | OrderWorkflow | AWS::StepFunctions::StateMachine | Standard validation/payment simulation workflow | N/A |
| Add | OrderWorkflowRole | AWS::IAM::Role | Two task invocation ARNs, workflow logs/delivery | N/A |
| Add | OrderValidationFunction | AWS::Lambda::Function | Java 17 read-only validation | N/A |
| Add | PaymentSimulationFunction | AWS::Lambda::Function | Java 17 payment simulation | N/A |
| Add | ValidationRole | AWS::IAM::Role | GetItem on Orders plus own logs | N/A |
| Add | PaymentRole | AWS::IAM::Role | Own log streams only | N/A |
| Add | ValidationLogGroup | AWS::Logs::LogGroup | 14-day validation logs | N/A |
| Add | PaymentLogGroup | AWS::Logs::LogGroup | 14-day simulation logs | N/A |
| Add | WorkflowLogGroup | AWS::Logs::LogGroup | 14-day ERROR workflow logs | N/A |
| Modify | CreateOrderFunction | AWS::Lambda::Function | Code only, shared artifact | False |
| Modify | GetOrderFunction | AWS::Lambda::Function | Code only, shared artifact | False |
| Modify | OrderProcessorFunction | AWS::Lambda::Function | Code only, shared artifact | False |
| Modify | NotificationFunction | AWS::Lambda::Function | Code only, shared artifact | False |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api | Dynamic Body dependency evaluation through API Lambda ARNs; actual definition unchanged | False |

Totals: 9 additions, 5 modifications listed by CloudFormation, 0 replacements, 0 deletions. New outputs: OrderWorkflowArn and OrderWorkflowLogGroupName.

At review time the artifact stack was unchanged; packages, ASL JSON, and deployment template were uploaded to its existing bucket. Runtime workflow resources were subsequently provisioned through the approved execution, and exactly five manual simulation scenarios were verified. The existing SNS topic/subscription configuration is unchanged. No API smoke-test order was created or existing order modified.

## Approval boundary

The change set was executed only after explicit approval. All five manual scenarios matched expected statuses, history branches, and retry counts. The existing order remained unchanged and pipeline health checks passed. The opt-in workflow does not gate or replace stream processing; simulated declines do not undo PROCESSED or suppress existing notifications. See MILESTONE_5_DEPLOYMENT.md for exact ARNs, outcomes, and verification limits.
