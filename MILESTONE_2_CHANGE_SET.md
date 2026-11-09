# Milestone 2 change set review

Created 2026-11-08 using profile order-platform in us-east-1, account 839325698735.

- Stack: aws-order-platform-dev
- Change set: samcli-deploy1794164004
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/samcli-deploy1794164004/a455dc01-c88f-4198-aae6-3127135a7fd6
- Initially reviewed with change set status CREATE_COMPLETE and execution status AVAILABLE.
- Executed after explicit approval on 2026-11-08. Stack reached UPDATE_COMPLETE.
- Packages/template uploaded to the existing artifact bucket; artifact stack unchanged.

| Action | Logical resource | Type | Details | Replacement |
| --- | --- | --- | --- | --- |
| Add | OrderProcessorFunction | AWS::Lambda::Function | Java 17 worker | N/A |
| Add | OrderProcessorFunctionOrderInserted | AWS::Lambda::EventSourceMapping | INSERT-filtered stream trigger, partial batch retries | N/A |
| Add | ProcessorRole | AWS::IAM::Role | Worker execution permissions | N/A |
| Add | ProcessorLogGroup | AWS::Logs::LogGroup | 14-day worker logs | N/A |
| Modify | OrdersTable | AWS::DynamoDB::Table | StreamSpecification: NEW_IMAGE | False |
| Modify | CreateOrderFunction | AWS::Lambda::Function | Code update; dynamic Role evaluation via CreateRole.Arn | False |
| Modify | GetOrderFunction | AWS::Lambda::Function | Code update; dynamic Role evaluation via GetRole.Arn | False |
| Modify | CreateRole | AWS::IAM::Role | Dynamic Policies evaluation via OrdersTable.Arn; definition unchanged | False |
| Modify | GetRole | AWS::IAM::Role | Dynamic Policies evaluation via OrdersTable.Arn; definition unchanged | False |
| Modify | OrdersApi | AWS::ApiGatewayV2::Api | Dynamic Body evaluation via both API Lambda ARNs; definition unchanged | False |

Totals: 4 additions, 6 modifications reported by CloudFormation, 0 replacements, 0 deletions. Processed-template comparison confirms the existing IAM role definitions and API definition are identical. The only directly changed existing resource properties are the two API Lambda Code properties and OrdersTable.StreamSpecification. No changes are intended to the table name, partition key, existing data, API routes, or existing permissions. Enabling streams does not backfill existing orders.

## Deployment verification

Executed the existing reviewed change set samcli-deploy1794164004; no additional infrastructure changes were made.

- Application stack: UPDATE_COMPLETE.
- Worker: aws-order-platform-dev-OrderProcessorFunction-nQ0bkYf9pLGi, Active, java17, LastUpdateStatus Successful.
- Event source mapping: 3029b301-0243-4e63-9c60-303398689328, Enabled, LastProcessingResult OK.
- API: https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com
- Sample order: bbb1e084-d3bb-4f31-951e-d7f0993a8bef (retained).
- POST: 201/PENDING. First GET: 200/PENDING. Second GET: 200/PROCESSED; all customer/product/quantity/price fields matched.
- Worker CloudWatch log group: aws-order-platform-dev-ProcessorLogGroup-JKoDmIJKaJSX.
- Worker request ID: 89c20af6-116f-472b-806a-eb5646f3e709.
- All currently available worker logs were inspected, including initialization and invocation output. Successful processOrder JSON log matched the test order; no errors, exceptions, or SLF4J warnings were present.
