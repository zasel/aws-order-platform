# Milestone 6 CloudFormation change set review

Created 2026-11-09 in account 839325698735 using profile order-platform, region us-east-1.

- Stack: aws-order-platform-dev
- Change set: samcli-deploy1794255932
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/samcli-deploy1794255932/b63e10f5-182a-4218-85f2-68362110bce8
- Initial review status: CREATE_COMPLETE / AVAILABLE. Subsequently executed after explicit user approval; stack reached UPDATE_COMPLETE. See MILESTONE_6_DEPLOYMENT.md for verification and authentication blockers.
- Parameters: CognitoDomainPrefix=order-platform-dev; DashboardCallbackUrl=http://localhost:5173/.

## Verification before creation

1. AppSync default authentication is AMAZON_COGNITO_USER_POOLS, restricted to the new DashboardUserPoolClient through AppIdClientRegex. getOrder and onOrderUpdate explicitly require aws_cognito_user_pools. Order output supports both Cognito and IAM.
2. AWS_IAM is the additional API authentication mode. publishOrderUpdate explicitly requires aws_iam. The Java backend signs GraphQL requests with its execution-role credentials, signing service appsync in us-east-1. No browser AWS credentials or client secret are introduced.
3. AppSyncOrdersRole grants only dynamodb:GetItem on OrdersTable.Arn. Resolver uses consistent GetItem. No table writes or scans.
4. OrderDashboardRule targets only AppSyncPublisherFunction. AppSyncPublisherPermission grants events.amazonaws.com InvokeFunction only on that function, conditioned on the exact rule ARN and account ID. It does not give the rule permission to invoke other functions; unrelated pre-existing EventBridge rules/permissions are unchanged.
5. Publisher role has appsync:GraphQL only on this API's /types/Mutation/fields/publishOrderUpdate ARN, plus GetItem on Orders and own-log-stream writes. No wildcard GraphQL, SNS, SQS, workflow, or order-write permissions.
6. Compared deployed and proposed templates: existing EventBridge rule, queue, queue policy, DLQ, topic, notification IAM, table, streams configuration and event mappings are unchanged. Existing worker/notification handler settings are unchanged; only shared Lambda code artifact references change. Live behavior is not retested because execution is not authorized.
7. No AWS::SNS::Subscription is present. Existing workflow remains manual, with no Events/automatic trigger. Existing workflow role and API definitions are identical despite CloudFormation dependency reevaluation entries.
8. Every modification has Replacement=False. There are no Remove actions, conditional replacements, or deletions.
9. README documents Node/npm requirements, configuration from future outputs, localhost:5173 callback, PKCE, HTTPS for future hosting, and local dev/production build commands. No frontend hosting resources are included. The React frontend was not uploaded or deployed.

SAM build and SAM validate --lint passed again before creation. Prior implementation validation: 101 Java tests and 12 frontend tests passed.

## Exact resource changes reported by CloudFormation

| Action | Logical ID | Resource type | Replacement / details |
| --- | --- | --- | --- |
| Add | AppSyncGetOrderResolver | AWS::AppSync::Resolver | N/A; read-only query |
| Add | AppSyncNoneDataSource | AWS::AppSync::DataSource | N/A; publication passthrough |
| Add | AppSyncOrdersDataSource | AWS::AppSync::DataSource | N/A; existing Orders table |
| Add | AppSyncOrdersRole | AWS::IAM::Role | N/A; GetItem only |
| Add | AppSyncPublishResolver | AWS::AppSync::Resolver | N/A; IAM mutation |
| Add | AppSyncPublisherFunction | AWS::Lambda::Function | N/A; Java 17 publisher |
| Add | AppSyncPublisherInvokeConfig | AWS::Lambda::EventInvokeConfig | N/A; bounded async retries |
| Add | AppSyncPublisherLogGroup | AWS::Logs::LogGroup | N/A; retention 14 days |
| Add | AppSyncPublisherPermission | AWS::Lambda::Permission | N/A; exact EventBridge rule/account |
| Add | AppSyncPublisherRole | AWS::IAM::Role | N/A; mutation/GetItem/own logs |
| Add | DashboardManagedLoginBranding | AWS::Cognito::ManagedLoginBranding | N/A; new client branding |
| Add | DashboardUserPoolClient | AWS::Cognito::UserPoolClient | N/A; public code-flow client |
| Add | OrderDashboardRule | AWS::Events::Rule | N/A; independent fanout |
| Add | OrderGraphqlApi | AWS::AppSync::GraphQLApi | N/A; Cognito plus IAM |
| Add | OrderGraphqlSchema | AWS::AppSync::GraphQLSchema | N/A; reviewed schema |
| Modify | CreateOrderFunction | AWS::Lambda::Function | False; Code only |
| Modify | GetOrderFunction | AWS::Lambda::Function | False; Code only |
| Modify | NotificationFunction | AWS::Lambda::Function | False; Code only |
| Modify | OrderProcessorFunction | AWS::Lambda::Function | False; Code only |
| Modify | OrderValidationFunction | AWS::Lambda::Function | False; Code only |
| Modify | PaymentSimulationFunction | AWS::Lambda::Function | False; Code only |
| Modify | OrderWorkflow | AWS::StepFunctions::StateMachine | False; DefinitionS3Location only |
| Modify | OrderWorkflowRole | AWS::IAM::Role | False; dependency reevaluation, actual definition unchanged |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api | False; dependency reevaluation, actual definition unchanged |

Totals: **15 additions, 9 modifications, 0 replacements, 0 deletions**.

The six Lambda functions share the Maven package with the new publisher. Their Code references therefore change, while their handlers/configuration stay the same. The workflow definition was uploaded under milestone-6 instead of aws-order-platform-dev in the same existing artifact bucket. Readback confirmed the old and new workflow artifacts are byte-identical to the local ASL; no workflow behavior changes or execution is introduced. Readback also confirmed the uploaded GraphQL schema exactly matches the reviewed local schema.

Four new outputs: AppSyncGraphqlUrl, AppSyncApiId, DashboardAppClientId, DashboardCallbackUrl. Existing Postman client, Cognito pool/domain, and REST audience remain unchanged. The existing artifact stack was not updated; backend code, schema, workflow and template artifacts were uploaded to its bucket as needed to create the change set.

## Approval boundary

Do not execute until the user approves this exact change set. No API invocation, workflow execution, SNS subscription, frontend deployment, commit or push was performed. Runtime authentication, AppSync resolver behavior, WebSocket integration, and pipeline smoke tests remain future post-deployment checks. Delivery and ownership limitations are documented in MILESTONE_6_PLAN.md.
