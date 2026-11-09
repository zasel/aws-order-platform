# Milestone 4 — local implementation and deployment review

Target: account 839325698735, profile order-platform, region us-east-1, stack aws-order-platform-dev.

Status: implemented, locally verified, deployed after approval through samcli-deploy1794249063, and authenticated end-to-end verification passed. Stack is UPDATE_COMPLETE. POST returned 201/PENDING, GET returned 200/PROCESSED, correlated logs confirmed SNS acceptance, and both queues reported zero messages after processing. See MILESTONE_4_CHANGE_SET.md for evidence. No SNS subscriptions or unrelated infrastructure changes were made.

## Proposed CloudFormation additions

| Logical ID | Resource type |
| --- | --- |
| OrderEventBus | AWS::Events::EventBus |
| OrderProcessedRule | AWS::Events::Rule |
| NotificationQueue | AWS::SQS::Queue |
| NotificationDeadLetterQueue | AWS::SQS::Queue |
| NotificationQueuePolicy | AWS::SQS::QueuePolicy |
| OrderNotificationTopic | AWS::SNS::Topic |
| NotificationRole | AWS::IAM::Role |
| NotificationLogGroup | AWS::Logs::LogGroup |
| NotificationFunction | AWS::Lambda::Function |
| NotificationFunctionNotificationMessages | AWS::Lambda::EventSourceMapping (SAM-generated) |

## Proposed existing-resource changes

- ProcessorRole: events:PutEvents only on OrderEventBus.Arn, preserving its existing table/stream/log permissions.
- OrderProcessorFunction: new code publishes after a successful conditional transition; environment adds ORDER_EVENT_BUS; depends on the rule's queue policy so the target is configured before publication starts.
- CreateOrderFunction / GetOrderFunction: the shared Maven artifact now contains EventBridge/SNS SDKs and notification code, so Code-only updates are expected. Their handler source and configuration do not change.
- Outputs: event bus name, main/DLQ queue URLs, SNS topic ARN.
- Dependency evaluations may appear for resources referencing modified functions/roles; inspect the real change set after approval.

Offline SAM transformation compared the Milestone 3 baseline with Milestone 4 using normalized CodeUri values: ten additions; only ProcessorRole and OrderProcessorFunction existing definitions changed. No deletions. Cognito, API authorization/routes, OrdersTable and NEW_IMAGE stream specification, existing DynamoDB event mapping, other roles, and existing log groups are unchanged. No subscription resource or inline subscription exists. No replacements or artifact-stack changes are intended. This is a local review, not a CloudFormation-generated change set.

## Delivery and IAM settings

- Event source com.example.orders, detail-type OrderProcessed; detail has orderId and PROCESSED status. Rule forwards the full envelope to standard SQS.
- Main queue: 180-second visibility, four-day retention, SQS-managed encryption. DLQ: 14-day retention, maxReceiveCount 3, redrive restricted to the main queue.
- Notification function: Java 17, 30-second timeout, batch five, zero batch window, ReportBatchItemFailures. Invalid records and SNS errors return only failed message IDs; successful records can be deleted by Lambda. No custom delete calls are made.
- Notification role: ReceiveMessage/DeleteMessage/GetQueueAttributes only on its queue, sns:Publish only on its topic, and writes only to its own 14-day log group. No table or Cognito permissions.
- Queue policy: events.amazonaws.com SendMessage only from OrderProcessedRule.Arn in this account. No broad managed policies are introduced.
- EventBridge retries delivery up to 185 times / 24 hours. The SQS consumer DLQ does not cover target delivery failures before a message reaches SQS; no EventBridge target DLQ is added.
- Structured logs correlate orderId, EventBridge eventId, SQS messageId/receiveCount, SNS message ID, and Lambda requestId without dumping bodies or exception text.

## Explicit reliability limits

A failed PENDING conditional update never calls PutEvents. The status update and publication are separate operations: a crash, ambiguous DynamoDB response, or publication failure after commit can leave PROCESSED without an event. Known post-update publish failures are logged as orderEventPublishFailed and return a stream failure; replay is skipped by the condition. Guaranteed recovery requires an outbox or another explicitly approved design.

Standard SQS/EventBridge/SNS and SDK retries can duplicate downstream notifications. The consumer publishes the same eventId on redelivery for subscriber deduplication; it does not introduce a persistent deduplication store. No exactly-once delivery guarantee is made. An SNS topic without subscribers can accept messages but delivers no email and has no inspectable inbox.

## Local verification results

- mvn clean test: 63 passed, 0 failures/errors/skips.
- Tests cover status-update/publish ordering, failed-condition duplicate suppression, EventBridge per-entry/exception/missing-ack failures, stream failure checkpoints, the dual-write gap, valid and invalid SQS envelopes, SNS success/failure/missing acknowledgement, mixed partial batches, downstream duplicate behavior, JSON correlation logs, visibility/redrive settings, IAM boundaries, and no subscriptions.
- sam build: succeeded for CreateOrderFunction, GetOrderFunction, OrderProcessorFunction, and NotificationFunction.
- sam validate --lint: passed using workspace-local SAM CLI 1.171.0.
- Offline SAM transformation verified the generated SQS mapping's batch/partial-failure configuration and unchanged existing infrastructure definitions outside the processor changes.

After approval, create and review a real change set before execution. Stop for deletions, replacements, unexpected Cognito/table/stream/API changes, or any SNS subscription. After separately approved execution, follow README.md to create an authenticated order and correlate processor/notification logs and SNS message ID. DLQ fault injection requires explicit approval; no messages were sent or live fault tests run during implementation.
