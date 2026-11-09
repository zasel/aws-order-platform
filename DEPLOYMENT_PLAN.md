# Development deployment plan

## SLF4J fix deployment — 2026-11-08

- Profile order-platform, region us-east-1, account 839325698735 verified.
- Reviewed change set samcli-deploy1794161359 before execution. Both Lambda Code properties changed. CloudFormation also listed a dynamic OrdersApi Body dependency evaluation caused by the Lambda ARN references; comparison of current/proposed processed templates proved they were identical except for the two Lambda Code properties, including an unchanged API definition. No additions, deletions, replacements, or unrelated changes.
- Application stack reached UPDATE_COMPLETE; both functions Active with LastUpdateStatus Successful.
- POST /orders returned 201/PENDING and GET /orders/{orderId} returned 200 with matching customerId, productId, quantity, price, orderId, and status.
- Sample order retained: a5feb2e8-1f58-49e4-bceb-7f4d0dfdd77c.
- Inspected new cold-start streams in both CloudWatch groups, including INIT_START, START, structured application success logs, END, and REPORT. Neither stream contained the SLF4J StaticLoggerBinder warning.
- POST request ID: 7ca87e43-afea-4676-81b6-14d669bb0279; GET request ID: 7b2c083f-21c3-49f3-9e10-d0ce9e8419be.
- API endpoint unchanged: https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com

## Initial deployment record

Status: deployed on 2026-11-08 after explicit approval. Both stacks are CREATE_COMPLETE in account 839325698735, region us-east-1, using profile order-platform. The execution steps below are retained for reference; do not rerun them as a new deployment.

## Deployment result

- Artifact change set initial-artifacts-utf8: reviewed one expected S3 bucket addition before execution.
- Application change set samcli-deploy1794160488: reviewed 12 expected resource additions before execution; no updates, replacements, or deletions.
- aws-order-platform-dev-artifacts: CREATE_COMPLETE.
- aws-order-platform-dev: CREATE_COMPLETE.
- Create Lambda: aws-order-platform-dev-CreateOrderFunction-TU5A7K9CALNS, Active, java17, LastUpdateStatus Successful.
- Get Lambda: aws-order-platform-dev-GetOrderFunction-nYSAThYalxig, Active, java17, LastUpdateStatus Successful.
- Table: aws-order-platform-dev-Orders, ACTIVE, orderId HASH partition key.
- API URL: https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com
- No API or Lambda invocation was performed. No smoke-test orders were created.
- Initial artifact change set initial-artifacts failed parsing because of a UTF-8 byte-order mark. Saved artifacts.yaml without the mark, created and reviewed the corrected change set, and deployed successfully. No unrelated infrastructure changes were made.

## Historical preflight and approved plan

Read-only preflight completed on 2026-11-08 using the real order-platform profile in us-east-1:

- STS returned account 839325698735 and principal arn:aws:iam::839325698735:user/order-platform-dev.
- CloudFormation reported aws-order-platform-dev does not exist.
- CloudFormation reported aws-order-platform-dev-artifacts does not exist.
- DynamoDB reported aws-order-platform-dev-Orders does not exist.

The current templates therefore plan new resources. They contain no references to existing unrelated resources, resource imports, or account-wide settings. Recheck immediately before deployment and inspect both change sets; stop on unexpected existing resources or updates/deletes.

The artifact bucket is necessary for SAM to upload the Java deployment packages before Lambda creation. A separate stack is a design choice, not an AWS requirement: it bootstraps a bucket owned by a template without using SAM's automatically managed bucket. An approved existing deployment bucket could be used instead.

Illustrative monthly estimate in us-east-1, before credits/free tier: about $0.15 for 10,000 POSTs and 10,000 GETs, 512 MB Lambda at 500 ms average billed duration, items under 1 KB, 0.01 GB average table storage, 0.04 GB logs ingested and 0.02 GB retained, and 0.1 GB deployment artifacts with occasional uploads. Approximate components: API $0.020; Lambda $0.087; DynamoDB requests/storage $0.010; CloudWatch $0.021; S3 $0.003 plus small request charges. This is an assumption-based estimate, not measured usage or a spending cap. Data transfer, taxes, log queries, accumulated data/artifacts, retries, and unexpected public traffic can add costs. Free-tier eligibility and shared allowances have not been checked.

Pricing sources: https://aws.amazon.com/api-gateway/pricing/ ; https://aws.amazon.com/lambda/pricing/ ; https://aws.amazon.com/dynamodb/pricing/ ; https://aws.amazon.com/cloudwatch/pricing/ ; https://aws.amazon.com/s3/pricing/

| Setting | Value |
| --- | --- |
| AWS CLI profile | `order-platform` |
| Region | `us-east-1` |
| Application stack | `aws-order-platform-dev` |
| Artifact stack | `aws-order-platform-dev-artifacts` |
| DynamoDB table | `aws-order-platform-dev-Orders` |

## Resources and behavior

The application template creates an API Gateway HTTP API with POST /orders and GET /orders/{orderId}, two Java 17 Lambda functions, a DynamoDB table with on-demand billing and orderId partition key, two execution roles, and three CloudWatch log groups with 14-day retention. SAM also generates the API stage, integrations, routes, and Lambda invocation permissions.

The POST role can only PutItem on this table; the GET role can only GetItem. Each role can CreateLogStream and PutLogEvents in its respective log group. The routes are public for this learning milestone. Deployment enables billable AWS resources; no cost estimate has been calculated.

The separate artifacts.yaml SAM template creates a private, encrypted S3 artifact bucket. Its physical name is generated by CloudFormation. This avoids creating a bucket outside the templates via --resolve-s3. Both stacks are included in the requested approval scope.

## Local verification already completed

- Maven clean test: 24 tests, zero failures, errors, or skips.
- SAM build: succeeded; output is .aws-sam/build/template.yaml.
- SAM validate --lint: passed for template.yaml; artifacts.yaml also passed in the preceding milestone verification.

## Execution after approval

Run these steps sequentially and stop if any command fails. The commands below have not been executed as part of preparing this plan.

1. Recheck the real profile's identity and existing stacks/table immediately before deployment. Confirm that the returned account is 839325698735 before provisioning. A missing stack/table is expected on an initial deployment; handle ResourceNotFound/ValidationError separately from credentials or authorization errors. Earlier local SAM validation used a temporary region-only profile configuration; the read-only preflight above used real deployment credentials.

```powershell
aws sts get-caller-identity --profile order-platform --region us-east-1
aws cloudformation describe-stacks --stack-name aws-order-platform-dev --profile order-platform --region us-east-1
aws cloudformation describe-stacks --stack-name aws-order-platform-dev-artifacts --profile order-platform --region us-east-1
aws dynamodb describe-table --table-name aws-order-platform-dev-Orders --profile order-platform --region us-east-1
```

If either stack exists, inspect its resources and proposed updates before execution. Do not adopt or replace an independently owned table. Resolve missing/expired credentials using the profile's configured authentication method; never write credentials into this repository.

2. Deploy the artifact stack and retrieve its bucket name:

```powershell
sam deploy --template-file artifacts.yaml --stack-name aws-order-platform-dev-artifacts --region us-east-1 --profile order-platform --confirm-changeset
$artifactBucket = aws cloudformation describe-stacks --stack-name aws-order-platform-dev-artifacts --region us-east-1 --profile order-platform --query "Stacks[0].Outputs[?OutputKey=='ArtifactBucket'].OutputValue | [0]" --output text
```

Verify that artifactBucket contains the expected bucket name before continuing. Review the SAM change set at its confirmation prompt.

3. Deploy the locally built application, reviewing the change set before confirming execution:

```powershell
sam deploy --template-file .aws-sam/build/template.yaml --stack-name aws-order-platform-dev --s3-bucket $artifactBucket --s3-prefix aws-order-platform-dev --capabilities CAPABILITY_IAM --region us-east-1 --profile order-platform --confirm-changeset
aws cloudformation describe-stacks --stack-name aws-order-platform-dev --region us-east-1 --profile order-platform --query "Stacks[0].Outputs" --output table
```

CAPABILITY_IAM acknowledges the two execution roles. Use the existing built artifacts only while the source/template remain unchanged; rebuild and validate after any edits. Leave CloudFormation rollback enabled. If deployment fails, inspect stack events and fix the cause before retrying.

4. Verify the deployed API using the ApiUrl output: create an order and expect 201/PENDING, retrieve its returned ID and expect 200 with matching fields, retrieve an unknown ID and expect 404, and submit invalid input and expect 400. Inspect the function and API CloudWatch log groups for structured logs. These smoke checks create sample order data in the deployed table.

## Cleanup

Cleanup requires a separate explicit request because it deletes data. Delete the application stack first, then empty only the verified artifact bucket and delete the artifact stack. Application stack deletion removes the DynamoDB table and log groups. See README.md for cleanup commands, substituting the stack names above.
