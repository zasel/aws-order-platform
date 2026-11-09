# Milestone 3: Cognito authentication implementation plan

Target: account 839325698735, profile order-platform, region us-east-1, stack aws-order-platform-dev.

This file records the original local implementation plan. Milestone 3 was subsequently deployed through explicitly approved change set samcli-deploy1794173739 and reached UPDATE_COMPLETE. See MILESTONE_3_CHANGE_SET.md for deployed outputs and verification. No test users were created; valid-user token testing remains pending.

## Planned resources

| Resource | Plan |
| --- | --- |
| OrdersUserPool | Add Cognito Essentials email user pool, verified-email signup/recovery |
| OrdersResourceServer | Add orders/read and orders/write scopes |
| OrdersUserPoolClient | Add public code-grant client, GenerateSecret false, Postman browser callback |
| OrdersUserPoolDomain | Add managed login v2, prefix order-platform-dev with account ID suffix by default |
| OrdersManagedLoginBranding | Add template-managed default branding for the app client |
| OrdersApi | Modify OpenAPI to add native JWT authorizer and protect both routes with scopes |
| Outputs | Add user pool/client IDs, issuer, login base URL, authorize/token endpoints, callback, and scopes |
| Parameters | Add validated CognitoDomainPrefix, maximum 50 characters before account suffix |
| Existing Lambda, table, stream mapping, IAM, and log resources | Definitions and business logic unchanged; rebuilt code archives can still cause Code-only changes in a future change set |

The JWT issuer is the cognito-idp regional user-pool URL and the audience is this app client's ID. Cognito access tokens normally supply client_id instead of aud; API Gateway supports that validation. POST requires orders/write and GET requires orders/read. ID tokens lack these scopes. Authorization runs in API Gateway with no new Lambda IAM permissions or token-validation code.

The client supports only the OAuth authorization-code grant, with Postman sending S256 PKCE parameters. Callback: https://oauth.pstmn.io/v1/browser-callback. No client secret or credentials are stored in the repository. Cognito has no CloudFormation toggle that forces PKCE for all authorizations; the documented Postman flow must send the challenge and verifier. Tokens expire after 15 minutes (access/ID) and one day (refresh).

Self-signup is enabled for test users through Cognito managed login after deployment, with email confirmation. Users are application data, not template-created test identities. All signed-in users of this client can request both scopes; per-customer order isolation is outside this milestone. Existing clients must start supplying access tokens after deployment. The stream worker remains independent of user authentication.

## Local validation

- mvn clean test: 38 passed, zero failures/errors/skips, including six authentication-template contract tests and all eight worker tests.
- sam build: succeeded for all three Java 17 functions.
- sam validate --lint: passed using workspace-local SAM CLI 1.171.0 / cfn-lint 1.58.0.
- The globally installed SAM CLI 1.104.0 linter initially rejected modern Cognito resource types/properties. Current tooling was installed under .aws-sam/tooling; no global CLI or AWS resource configuration was changed.
- Offline SAM transformation confirmed a JWT security scheme, orders/write on POST /orders, and orders/read on GET /orders/{orderId}.
- Compared before/after templates and their local SAM transformations: five Cognito additions, API authorization changes, no removed resources. All existing processed resource definitions except OrdersApi were identical after normalizing local CodeUri values for the comparison. This is a local review, not an AWS-generated change set.

## Approval boundary

After approval, verify account/stack state, reuse the existing artifact bucket, create a change set without execution, and inspect all changes. Expect five Cognito resource additions and an OrdersApi modification; native JWT authorizer creation is represented inside the API OpenAPI import. Review any rebuilt Lambda Code updates and dependency evaluations. Stop for deletions, replacements, stream/worker configuration changes, or unrelated infrastructure modifications.

Only after execution approval, deploy and run the README Postman tests: authenticated POST 201/PENDING, authenticated GET 200 then PROCESSED, missing/invalid/expired token 401, ID token or insufficient scope 403, and authenticated handler validation/not-found checks. Local tests do not validate live Cognito sessions, domain availability, email delivery, or API Gateway JWT rejection. No deployment, email, token, or endpoint test was performed in this milestone.
