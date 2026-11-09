# Milestone 5 — Step Functions implementation and local review

Target: C:\Projects\aws-order-platform; profile order-platform, region us-east-1, account 839325698735, stack aws-order-platform-dev.

Status: implemented, locally verified, and deployed after explicit approval through samcli-deploy1794251983. Stack is UPDATE_COMPLETE; all nine resources, IAM policies, STANDARD type, logging, and five deterministic manual workflow scenarios were verified. See MILESTONE_5_CHANGE_SET.md for the review and MILESTONE_5_DEPLOYMENT.md for execution ARNs/outcomes. Existing order data remained unchanged; pipeline read-only health checks passed. No automatic triggers, subscriptions, real payment calls, new orders, or extra infrastructure were created.

## Architecture and tradeoffs

An explicitly started Standard state machine validates an existing order using the same DynamoDB Orders table, then simulates payment. It has no API/stream/EventBridge/schedule trigger and does not write the order, publish OrderProcessed, or send notifications. The existing POST → DynamoDB Streams → EventBridge → SQS → SNS pipeline remains independent and unchanged. Validation accepts either PENDING or PROCESSED because the stream worker may complete first.

The stream worker remains the sole lifecycle writer. A simulated decline or failure does not gate, reverse, or suppress processing/notifications. This is a separate orchestration learning exercise, not a production payment gate. Replacing the lifecycle owner would require a separately approved redesign, including notification/outbox handling. All payment results are simulated; no provider, charge, card data, ledger, new DynamoDB table, or persistent payment record is introduced.

## Workflow behavior

Definition: statemachine/order-workflow.asl.json.

- ValidateOrder Task reads and validates an existing order and computes price × quantity. Missing/invalid input or order returns a business validation result; storage failures become retryable OrderValidationUnavailableException.
- IsOrderValid Choice routes to SimulatePayment or InvalidOrder Fail.
- SimulatePayment Task receives stored amount, paymentMode, transientFailures, and $$ environment State.RetryCount.
- IsPaymentApproved Choice routes to WorkflowSucceeded Succeed or PaymentDeclined Fail.
- Both Tasks have Retry/Catch. Validation uses two retries; payment uses three. Backoff is exponential from one second. Lambda service/throttling/timeout errors are included. Permanent simulation failures are caught immediately. Task timeouts are 20 seconds, Lambda timeouts 15 seconds, whole workflow timeout 180 seconds.
- Catch terminals are ValidationFailed and PaymentFailed, with distinct final error names. A decline intentionally ends with execution status FAILED in this lab.

| Input mode | Expected terminal | Payment calls |
| --- | --- | --- |
| APPROVE (default) | WorkflowSucceeded | 1 |
| DECLINE | PaymentDeclined | 1 |
| TRANSIENT, failures=2 (default) | WorkflowSucceeded | 3 |
| TRANSIENT, failures=4 | PaymentFailed, retries exhausted | 4 |
| FAIL | PaymentFailed, permanent simulated error | 1 |
| Missing/invalid order/options | InvalidOrder | 0 |

transientFailures accepts integers 0–10. A client-supplied retryCount is ignored; the workflow passes the state context. No container-local counters or sleeps are used. For identical order/mode/normalized amount, successful simulation output and simulationId are deterministic across invocations. There are no side effects beyond logs. Standard StartExecution name/input idempotency and 90-day name reuse rules are documented in README.md; they are not a substitute for durable idempotency with a future real provider. Redrive resets retry counts, and validation is a read snapshot rather than a locked financial record.

## Proposed CloudFormation additions

| Logical ID | Transformed type | Purpose |
| --- | --- | --- |
| OrderWorkflow | AWS::StepFunctions::StateMachine | Standard simulation workflow |
| OrderWorkflowRole | AWS::IAM::Role | Invoke only its two tasks, scoped log writes, required log delivery APIs |
| OrderValidationFunction | AWS::Lambda::Function | Java 17 read-only validation |
| PaymentSimulationFunction | AWS::Lambda::Function | Java 17 pure payment simulation |
| ValidationRole | AWS::IAM::Role | GetItem on Orders plus own logs |
| PaymentRole | AWS::IAM::Role | Own logs only |
| ValidationLogGroup | AWS::Logs::LogGroup | 14-day validation logs |
| PaymentLogGroup | AWS::Logs::LogGroup | 14-day simulation logs |
| WorkflowLogGroup | AWS::Logs::LogGroup | 14-day ERROR workflow logs, no execution payloads |

New outputs: OrderWorkflowArn and OrderWorkflowLogGroupName. The ASL definition uses SAM DefinitionUri and substitutions for the two task ARNs.

Local source-template comparison and offline SAM transformation verified nine additions, zero removed resources, and identical existing resource definitions after normalizing code archive references. No existing stream worker, mapping, EventBridge, SQS, SNS, Cognito, API route/authorizer, table, role, or log definition is changed. All six functions share one Maven artifact, so the four existing functions are expected to receive Code-only updates when deployed. Dependent ARN evaluations may also appear. No replacement, deletion, subscription, starter function, or automatic workflow trigger is intended. This is not an AWS-generated change set; inspect actual changes after separate approval.

## IAM and logging

ValidationRole can only GetItem on the Orders ARN and write its own log streams. PaymentRole has no data-plane permissions, only its own logs. OrderWorkflowRole can invoke exactly the validation/payment Lambda ARNs; its trust policy restricts states.amazonaws.com to the target account and named state machine ARN. Workflow log stream writes are scoped to its log group. Eight delivery/describe/resource-policy operations require Resource '*', as documented by AWS; no wildcard Lambda invocation or DynamoDB write permission is added. CloudWatch's service-managed log delivery configuration is part of enabling workflow logging.

Structured Lambda JSON logs correlate requestId/orderId/simulationId and retry/outcome/error type without raw inputs, customer/product identifiers, amounts, or exception text. Workflow logging is ERROR with IncludeExecutionData=false and a /aws/vendedlogs/states log-group prefix. Standard execution history still retains input/output, so README instructions prohibit tokens, passwords, and payment/customer data beyond orderId in the execution payload.

## Verification

- mvn clean test (workspace-local Maven repository, cached/offline): 94 passed, zero failures/errors/skips.
- sam build: succeeded for all six Java 17 functions and the workflow definition.
- sam validate --lint: passed with workspace-local SAM CLI 1.171.0.
- New tests: 19 handler cases, 8 behavior/ASL graph cases, 4 template IAM/authorship cases; all 63 existing cases passed.
- Offline behavior tests interpret the actual JSONPath ASL subset used here with real handlers and mocked storage, checking branches, retry counts, catches, terminal states, deterministic results, and no writes. They do not emulate AWS timeout/IAM/service behavior or validate StartExecution against the live service.

README.md contains architecture, input scenarios, stable execution names/input files, inspection commands, expected statuses, IAM/logging, and tradeoffs. Live validation of Lambda invocation, CloudWatch delivery, retry history, and unchanged order notifications requires separately approved deployment and execution. No AWS change set or workflow execution was created during implementation.
