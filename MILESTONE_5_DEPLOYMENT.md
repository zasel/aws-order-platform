# Milestone 5 deployment and execution verification

Date: 2026-11-09. Account 839325698735; profile order-platform; region us-east-1; stack aws-order-platform-dev.

Executed only approved change set samcli-deploy1794251983. Deployment waiter succeeded; stack is UPDATE_COMPLETE. All nine new resources are CREATE_COMPLETE. No extra infrastructure, automatic triggers, subscriptions, real payment calls, new orders, or existing order updates were performed.

## Resources and IAM

| Logical ID | Physical ID | Status |
| --- | --- | --- |
| OrderWorkflow | arn:aws:states:us-east-1:839325698735:stateMachine:aws-order-platform-dev-order-workflow | CREATE_COMPLETE |
| OrderWorkflowRole | aws-order-platform-dev-OrderWorkflowRole-PIETEeMqFvbi | CREATE_COMPLETE |
| OrderValidationFunction | aws-order-platform-dev-OrderValidationFunction-HZ4gTEFQTLPg | CREATE_COMPLETE |
| PaymentSimulationFunction | aws-order-platform-dev-PaymentSimulationFunction-GVcNt8QqKcVa | CREATE_COMPLETE |
| ValidationRole | aws-order-platform-dev-ValidationRole-xCiVjWjpkd9E | CREATE_COMPLETE |
| PaymentRole | aws-order-platform-dev-PaymentRole-vwMBHTmEbIQM | CREATE_COMPLETE |
| ValidationLogGroup | aws-order-platform-dev-ValidationLogGroup-4WZEmZyelnTs | CREATE_COMPLETE |
| PaymentLogGroup | aws-order-platform-dev-PaymentLogGroup-oC7CHWk2N4yd | CREATE_COMPLETE |
| WorkflowLogGroup | /aws/vendedlogs/states/aws-order-platform-dev-order-workflow | CREATE_COMPLETE |

State machine is STANDARD and ACTIVE. CloudWatch logging is ERROR with includeExecutionData=false and the configured workflow log destination. All three new log groups retain 14 days. Both Java 17 task functions are Active / LastUpdateStatus Successful. Live inline policies were verified: validation has GetItem only on Orders plus its own logs; payment is log-only; workflow invokes exactly the two task ARNs plus scoped log writes and the required delivery APIs.

## Deterministic manual executions

Existing order: 5e4fb540-bf4e-4ab9-937d-e9db6657b400. Stored amount used by simulation: 39.98. Stable names and canonical JSON were used. Exactly five executions were manually started.

| Scenario | Execution ARN | Final status | Terminal state | Payment calls | Retry counts | Outcome check |
| --- | --- | --- | --- | --- | --- | --- |
| approve | arn:aws:states:us-east-1:839325698735:execution:aws-order-platform-dev-order-workflow:m5-5e4fb540-bf4e-4ab9-937d-e9db6657b400-approve | SUCCEEDED | WorkflowSucceeded | 1 | [0] | True |
| decline | arn:aws:states:us-east-1:839325698735:execution:aws-order-platform-dev-order-workflow:m5-5e4fb540-bf4e-4ab9-937d-e9db6657b400-decline | FAILED | PaymentDeclined | 1 | [0] | True |
| transient | arn:aws:states:us-east-1:839325698735:execution:aws-order-platform-dev-order-workflow:m5-5e4fb540-bf4e-4ab9-937d-e9db6657b400-transient | SUCCEEDED | WorkflowSucceeded | 3 | [0, 1, 2] | True |
| exhausted | arn:aws:states:us-east-1:839325698735:execution:aws-order-platform-dev-order-workflow:m5-5e4fb540-bf4e-4ab9-937d-e9db6657b400-exhausted | FAILED | PaymentFailed | 4 | [0, 1, 2, 3] | True |
| permanent | arn:aws:states:us-east-1:839325698735:execution:aws-order-platform-dev-order-workflow:m5-5e4fb540-bf4e-4ab9-937d-e9db6657b400-permanent | FAILED | PaymentFailed | 1 | [0] | True |

Inputs:
```json
{
  "approve": {
    "orderId": "5e4fb540-bf4e-4ab9-937d-e9db6657b400",
    "paymentMode": "APPROVE",
    "transientFailures": 0
  },
  "decline": {
    "orderId": "5e4fb540-bf4e-4ab9-937d-e9db6657b400",
    "paymentMode": "DECLINE",
    "transientFailures": 0
  },
  "transient": {
    "orderId": "5e4fb540-bf4e-4ab9-937d-e9db6657b400",
    "paymentMode": "TRANSIENT",
    "transientFailures": 2
  },
  "exhausted": {
    "orderId": "5e4fb540-bf4e-4ab9-937d-e9db6657b400",
    "paymentMode": "TRANSIENT",
    "transientFailures": 4
  },
  "permanent": {
    "orderId": "5e4fb540-bf4e-4ab9-937d-e9db6657b400",
    "paymentMode": "FAIL",
    "transientFailures": 0
  }
}
```

Approval succeeded. Decline intentionally failed with PaymentDeclined after one payment call and no task exception. Transient recovery had two TransientPaymentException failures then succeeded on attempt three. Exhaustion had four transient failures, followed Catch to PaymentFailed, and ended with PaymentProcessingFailed. Permanent failure threw PermanentPaymentException once, followed Catch immediately without retry, and ended with PaymentProcessingFailed. Execution histories confirmed each branch and attempt count.

## Logs and unchanged pipeline

CloudWatch verified five validation successes, two approval results, one decline result, six expected transient error logs, one expected permanent error log, and ExecutionFailed records for the three expected failed executions. No unexpected validation or payment error types were found. Intermediate retry failures and final declined/failed states are expected simulated outcomes, not unexpected deployment failures.

The existing order was compared to its complete pre-deployment DynamoDB snapshot and is byte-for-byte equivalent as parsed attributes, with status still PROCESSED. No new OrderProcessed or notification log was emitted for it during workflow tests.

Existing Create/Get/Processor/Notification Lambdas are Active with successful update status. Both existing event source mappings are Enabled, the stream remains NEW_IMAGE, the EventBridge rule is ENABLED with its original SQS target, JWT route scopes remain in place, both queues report zero visible/in-flight/delayed messages, and SNS has zero subscriptions.

**Verification scope:** these were read-only pipeline configuration/health checks. No fresh authenticated POST-to-SNS transaction was submitted; the last full pipeline transaction remains the previously recorded Milestone 4 verification. No original order was reprocessed or altered as a test.

## Local evidence

- .aws-sam/milestone5-deployment-verification.json
- .aws-sam/milestone5-order-before.json
- .aws-sam/milestone5-workflow-results.json
- .aws-sam/milestone5-history-<scenario>.json
- .aws-sam/milestone5-logs-pipeline-verification.json

A local history-export datetime serialization error was corrected while reading histories; no additional executions were started. No unexpected AWS deployment or workflow errors were observed.
