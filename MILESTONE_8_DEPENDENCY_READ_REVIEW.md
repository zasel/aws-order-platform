# Milestone 8 dependency-read IAM correction

The failed execution ef8d3cdd-58ca-49cf-ac90-ae1f54700fa5 reached Failed; the application rolled back to UPDATE_ROLLBACK_COMPLETE. No new execution is authorized by this proposal.

## Exact Lambda execution roles

| Function | Execution role ARN |
| --- | --- |
| AppSyncPublisherFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-AppSyncPublisherRole-9WVyQxXWm9tm |
| AttachmentFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-AttachmentRole-zXiSi1NzvPzO |
| CreateOrderFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-CreateRole-9oJ6H11EpDdR |
| GetOrderFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-GetRole-fhTcdTAPs1lW |
| NotificationFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-NotificationRole-89VjxX7pmZyt |
| OrderProcessorFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-ProcessorRole-2kiAlV45JQYi |
| OrderValidationFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-ValidationRole-xCiVjWjpkd9E |
| PaymentSimulationFunction | arn:aws:iam::839325698735:role/aws-order-platform-dev-PaymentRole-vwMBHTmEbIQM |

## Exact CloudFormation errors

### NotificationFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-NotificationRole-89VjxX7pmZyt because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: 78b5a2cc-a60e-475c-8e87-489df18099a8) (SDK Attempt Count: 1)
```

### AttachmentFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-AttachmentRole-zXiSi1NzvPzO because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: f11cd298-deab-4cdc-bdec-cf81ae7bd23d) (SDK Attempt Count: 1)
```

### OrderProcessorFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-ProcessorRole-2kiAlV45JQYi because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: a4d5e08c-e9dd-4102-82da-6945579e3509) (SDK Attempt Count: 1)
```

### AppSyncPublisherFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-AppSyncPublisherRole-9WVyQxXWm9tm because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: a5c9e067-d862-4670-8880-d427b496262c) (SDK Attempt Count: 1)
```

### PaymentSimulationFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-PaymentRole-vwMBHTmEbIQM because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: bf1b6f55-9cf2-46b7-80b6-c6e617a90d21) (SDK Attempt Count: 1)
```

### CreateOrderFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-CreateRole-9oJ6H11EpDdR because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: 69165fd2-0fdc-4bd6-8bba-89100bf4c6a6) (SDK Attempt Count: 1)
```

### OrderValidationFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-ValidationRole-xCiVjWjpkd9E because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: 69c33b9f-f89b-47f7-9b13-f1def9ec0afd) (SDK Attempt Count: 1)
```

### GetOrderFunction

```text
Unable to retrieve Arn attribute for AWS::IAM::Role, with error message User: arn:aws:sts::839325698735:assumed-role/aws-order-platform-dev-ci-CloudFormationReleaseRole-cE9gYGiKMFif/AWSCloudFormation is not authorized to perform: iam:GetRole on resource: role aws-order-platform-dev-GetRole-fhTcdTAPs1lW because no identity-based policy allows the iam:GetRole action (Service: Iam, Status Code: 403, Request ID: 81ae9789-f6d7-4d1d-b5b8-abc6a9fe67ce) (SDK Attempt Count: 1)
```

## Audit and proposed change

The existing Phase1ExistingCodeOnly and ReviewedExistingResourceUpdates policies are preserved unchanged. Only ExistingDependencyReads is added by the generator and generated Phase 1 template. The optional future CodeDeploy template is not deployed and is not broadened.

| Reviewed resources | Existing update/read coverage | Additional dependency reads |
| --- | --- | --- |
| Eight Lambda code updates | Exact code update and Lambda provider reads; S3 artifact reads | IAM GetRole plus GetRolePolicy/ListRolePolicies/ListAttachedRolePolicies on exact eight execution roles |
| AppSyncPublisherPermission | AddPermission constrained to events.amazonaws.com; RemovePermission/GetPolicy on exact publisher | None for permission itself |
| OrderDashboardRule | Scoped DescribeRule/ListTargetsByRule/ListTagsForResource/PutRule/PutTargets/RemoveTargets | Existing publisher GetFunction coverage |
| OrderWorkflowRole | Scoped inline-policy reads/writes, list policies and GetRole | None for workflow role |
| OrderWorkflow | Scoped DescribeStateMachine/ListTagsForResource/UpdateStateMachine and PassRole only to states.amazonaws.com | WorkflowLogGroup Arn may need unscoped DescribeLogGroups; not granted |
| OrdersApi | GET/PUT/PATCH on exact existing API; Lambda ARN reads | No new API writes |

Other attribute dependencies: publisher GraphQLUrl needs the exact AppSync API read handler (GetGraphqlApi, GetGraphqlApiEnvironmentVariables, ListTagsForResource); attachment key Arn needs exact KMS key metadata reads (DescribeKey, GetKeyPolicy, GetKeyRotationStatus, ListResourceTags). Both are added. Ref dependencies on table/bucket/topic/bus/secret/user pool/client/log-group names use existing physical identifiers; no new data-plane reads or broad resource-provider read unions are added.

## Remaining permission risks

- Existing workflow log group Arn is a GetAtt dependency. logs:DescribeLogGroups requires Resource "*" and cannot be correctly scoped to the exact log group. It is not added under the resource-scoped-only constraint. This is a known possible next denial, so this correction is not a guarantee of retry success. If required, separately review a us-east-1-conditioned read-only wildcard exception; do not silently grant one.
- Other log-group provider read actions, resource tagging, Lambda configuration changes, and API child-resource writes are not requested because these properties did not change. Provider call paths may still expose further denials. No exact future call sequence is guaranteed by a change set or provider schema.
- No kms:Decrypt, secretsmanager:GetSecretValue, Cognito secret reads, data writes, iam:PassRole expansion, or new role mutation rights are added. AppSync environment metadata, IAM policies and KMS policy metadata become readable; this is an information-access expansion.
- The prior policy still allows PutRolePolicy/DeleteRolePolicy on only the workflow role. The arbitrary policy-content and deletion risks documented in MILESTONE_8_RELEASE_ROLE_REVIEW.md remain.
- The EventBridge custom-bus property-preview warning and conditional Lambda permission replacement remain unresolved operational risks.
- Deployment and rollback require preserved artifact objects; this change preserves existing artifact access. No automatic triggers or approval changes are made.

## Status

Support change set `milestone8-dependency-read-permissions-20261111-181201` is CREATE_COMPLETE / AVAILABLE, not executed. It lists three in-place modifications: CloudFormationReleaseRole (new ExistingDependencyReads policy), OrderPipeline and PipelineRole (dependent ARN evaluations). Zero additions, replacements or deletions. A semantic comparison with the deployed support template confirmed the new policy is the only template difference; all deployed parameters use previous values. Fourteen CI/CD tests, SAM lint on cicd/phase1.yaml and git diff --check passed. Application remains UPDATE_ROLLBACK_COMPLETE and the existing pipeline execution remains Failed. No support change set is executed, no pipeline stage approved and no application update or pipeline start performed.
