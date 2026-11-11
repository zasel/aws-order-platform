# Milestone 9: observability exercise record

Session evidence recorded 2026-11-11 in us-east-1 using profile order-platform, account 839325698735. This document consolidates prior exercises; writing it made no AWS calls or resource changes.

| Exercise | Outcome |
| --- | --- |
| CloudWatch inventory | All eight functions have native Lambda metrics and dedicated application log groups; application/workflow/build retention was 14 days. Processor IteratorAge and publisher async metrics were present. No project-prefixed persistent dashboards/alarms were found at initial inspection. |
| Logs Insights | Queried five groups, 20:50–21:05 UTC, for order `1da44450-7525-4fc8-90ea-963a9f41443b`; seven matching records. Correlated processor, AppSync and SNS by shared event ID `8a12d6d5-0a89-16da-9ee4-f6b5adbe8995`. |
| Temporary alarm | Created `aws-order-platform-dev-m9-test-getorder-errors`: AWS/Lambda Errors Sum >= 1, 60 seconds, one of one periods, notBreaching missing data, actions disabled/no SNS. Initial state INSUFFICIENT_DATA; later observed OK. Deleted only that alarm and verified empty metric/composite matches. |
| X-Ray | All eight functions PassThrough; workflow/AppSync tracing disabled. GetOrder execution role is CloudFormation-managed. No tracing or IAM change was made. Proposed local preparation stopped because changing GetRole/GetOrder conflicts with unfinished Phase 2 code-only guards. |
| CloudTrail | Event History accessible; CloudFormation/Lambda/IAM management events inspected. Account trail listing and regional describe-trails including shadows were empty. No trail or data-event logging was configured. |

Observed timeline on 2026-11-11 (UTC):

| Timestamp | Evidence |
| --- | --- |
| 20:53:40.813 | createOrder, HTTP 201 |
| 20:53:47.208 | orderEventPublished, EventBridge acknowledgment |
| 20:53:47.210 | processOrder, statusCode 200 |
| 20:53:47.649 | appSyncUpdatePublished |
| 20:53:51.899 | notificationPublished, SNS acknowledgment |
| 21:00:39.007 | attachmentUploadUrl, HTTP 200 |
| 21:02:12.866 | attachmentUrl, HTTP 400 |

Create-log to EventBridge-log: **6.395 seconds**; EventBridge-log to SNS-log: **4.691 seconds**; create-log to SNS-log: **11.086 seconds**. DynamoDB was updated before publication, but no distinct database-update timestamp permits isolating stream waiting/database latency. SNS subscriber receipt and browser subscription delivery are not proven by these backend logs.

At 21:02 UTC, AttachmentFunction metrics showed one invocation and zero Errors despite HTTP 400: the handler caught invalid input and returned a valid Lambda response. Lambda invocation success and application HTTP success are distinct.

CloudTrail representative successful management reads included DescribeStackResource, GetTemplate, GetFunctionConfiguration20150331v2, GetRolePolicy and ListAttachedRolePolicies, with identity type IAMUser. Event History supplies regional recent management events, not the order lifecycle or resource-level data events.

Next learning work: separately reviewed active tracing/configuration release, custom business metrics and actionable alerts; no current active-tracing or persistent-alarm claim. See [architecture review](MILESTONE_10_ARCHITECTURE_REVIEW.md) and [exam gap guide](MILESTONE_10_DVA_STUDY_GUIDE.md).
