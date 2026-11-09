# Milestone 4 change set review

Created 2026-11-09 for account 839325698735 using profile order-platform in us-east-1.

- Stack: aws-order-platform-dev
- Change set: samcli-deploy1794249063
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/samcli-deploy1794249063/8b09e7bb-ff66-4285-b978-74454eb0018f
- Initially reviewed with status CREATE_COMPLETE / AVAILABLE. Executed after explicit approval on 2026-11-09; stack reached UPDATE_COMPLETE.
- CognitoDomainPrefix remains order-platform-dev.

## Required prechecks before creation

Both template.yaml and .aws-sam/build/template.yaml passed all six checks:

1. NotificationQueuePolicy allows events.amazonaws.com sqs:SendMessage only on NotificationQueue.Arn, with aws:SourceArn restricted to OrderProcessedRule.Arn and aws:SourceAccount to this account. The rule targets the same queue.
2. SQS visibility is 180 seconds, equal to six times NotificationFunction's 30-second timeout.
3. NotificationQueue.RedrivePolicy uses NotificationDeadLetterQueue.Arn and maxReceiveCount 3.
4. NotificationFunction uses NotificationRole; sns:Publish is allowed only on OrderNotificationTopic.
5. OrderProcessorFunction uses ProcessorRole; events:PutEvents is allowed only on OrderEventBus.Arn, and ORDER_EVENT_BUS references that bus.
6. No AWS::SNS::Subscription resource or inline SNS Subscription exists. This was also confirmed in the actual proposed processed template.

## Exact CloudFormation resource changes

| Action | Logical resource ID | Resource type | Details | Replacement |
| --- | --- | --- | --- | --- |
| Add | NotificationDeadLetterQueue | AWS::SQS::Queue | Standard DLQ, 14-day retention | N/A |
| Add | NotificationQueue | AWS::SQS::Queue | Main standard queue, redrive after 3 receives | N/A |
| Add | NotificationQueuePolicy | AWS::SQS::QueuePolicy | Rule/account-scoped EventBridge delivery permission | N/A |
| Add | NotificationFunction | AWS::Lambda::Function | Java 17 SQS-to-SNS consumer | N/A |
| Add | NotificationFunctionNotificationMessages | AWS::Lambda::EventSourceMapping | SQS trigger, batch five, partial failures | N/A |
| Add | NotificationLogGroup | AWS::Logs::LogGroup | 14-day consumer logs | N/A |
| Add | NotificationRole | AWS::IAM::Role | Queue/topic/log-scoped execution permissions | N/A |
| Add | OrderEventBus | AWS::Events::EventBus | Custom orders bus | N/A |
| Add | OrderNotificationTopic | AWS::SNS::Topic | Standard topic, no subscriptions | N/A |
| Add | OrderProcessedRule | AWS::Events::Rule | OrderProcessed source/type match to main queue | N/A |
| Modify | CreateOrderFunction | AWS::Lambda::Function | Code only (shared package) | False |
| Modify | GetOrderFunction | AWS::Lambda::Function | Code only (shared package) | False |
| Modify | OrderProcessorFunction | AWS::Lambda::Function | Code and event-bus environment; dynamic role evaluation via ProcessorRole.Arn | False |
| Modify | ProcessorRole | AWS::IAM::Role | Policies: events:PutEvents on new bus ARN | False |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api | Dynamic Body evaluation through the two API Lambda ARNs; definition unchanged | False |

Totals: 10 additions, 5 modifications listed by CloudFormation, 0 replacements, 0 deletions. New outputs expose the event bus name, queue URLs, and SNS topic ARN.

Read-only comparison of current/proposed processed templates confirmed exactly ten added resources, no removed resources, and directly changed definitions only for the three existing Lambdas and ProcessorRole. CreateOrderFunction and GetOrderFunction differ only in Code. OrdersApi is identical, including Cognito JWT authorization and route scopes. OrdersTable, existing DynamoDB stream mapping, all five Cognito resources, and unrelated roles/log groups are unchanged. The artifact stack was not updated; new packages and the template were uploaded to its existing bucket.

The previously documented dual-write gap and at-least-once notification limitations still apply; see MILESTONE_4_PLAN.md and README.md.

## Approval boundary

The reviewed change set was executed after explicit approval. No additional infrastructure changes or SNS subscriptions were made.

## Deployment verification — 2026-11-09

- Account 839325698735, profile order-platform, region us-east-1 verified; deployment waiter completed successfully and stack is UPDATE_COMPLETE.
- All ten additions have nonempty physical IDs and CREATE_COMPLETE status. Direct read-only service checks verified the bus/rule, queues/policy, Lambda, mapping, role, topic, and log group exist.
- Event bus: aws-order-platform-dev-orders.
- Rule: aws-order-platform-dev-OrderProcessedRule-ZdoxqujVTGAh, ENABLED, targets arn:aws:sqs:us-east-1:839325698735:aws-order-platform-dev-notifications. The physical CloudFormation ID includes bus|rule-name; service lookup used the rule-name portion.
- Queue policy's rule ARN restriction verified; queue visibility 180 seconds, notification timeout 30 seconds, DLQ maxReceiveCount 3.
- NotificationFunction: aws-order-platform-dev-NotificationFunction-EtdBttmdOroj, Active, LastUpdateStatus Successful.
- SQS mapping: 2a7008b8-9341-4372-8aff-539c66591e00, Enabled, ReportBatchItemFailures configured.
- SNS topic: arn:aws:sns:us-east-1:839325698735:aws-order-platform-dev-order-notifications, verified zero subscriptions.
- Main queue: https://sqs.us-east-1.amazonaws.com/839325698735/aws-order-platform-dev-notifications.
- DLQ: https://sqs.us-east-1.amazonaws.com/839325698735/aws-order-platform-dev-notifications-dlq.
- Both queues currently report 0 visible, 0 in-flight, and 0 delayed messages. These counts are before an authenticated smoke test, not proof of successful processing.
- Notification log group: aws-order-platform-dev-NotificationLogGroup-8D8GBNNqugpe; no log events currently available. SNS publishing has not yet been verified.
- API: https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com.

Authenticated end-to-end verification was initially pending a valid token. After the user supplied .aws-sam/access-token.txt, all checks passed without printing or logging the token or changing infrastructure.

## Completed end-to-end verification — 2026-11-09

- POST /orders: HTTP 201/PENDING, orderId 5e4fb540-bf4e-4ab9-937d-e9db6657b400.
- GET of that order: HTTP 200/PROCESSED on the first poll; customer/product/quantity/price matched the request.
- Processor orderEventPublished and consumer notificationPublished logs matched orderId and EventBridge eventId f89a7a66-5a89-f501-ab64-18fbc3fd9a8a.
- SNS publication accepted: message ID 51de1e2e-cf1f-5dfc-bfc9-7d42d66d61c5.
- Notification request ID d0d01340-7b70-57ac-a564-702c6215f2b0. One matching success log was found; no ERROR logs for this order were found in processor/notification output.
- After publication, main queue and DLQ reported zero visible, zero in-flight, and zero delayed messages in two consecutive snapshots approximately five seconds apart. Counts are SQS approximate attributes; no messages were manually consumed, deleted, or purged.
- Stack remains UPDATE_COMPLETE. Test order retained. No infrastructure or subscription changes were made.
- Non-secret evidence: .aws-sam/milestone4-e2e-result.json. Token file was read only and not modified.
