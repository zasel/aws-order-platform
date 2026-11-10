# Dashboard Postman callback change set

Created 2026-11-09 for aws-order-platform-dev, account 839325698735, profile order-platform, region us-east-1.

- Change set: milestone6-dashboard-postman-callback
- ARN: arn:aws:cloudformation:us-east-1:839325698735:changeSet/milestone6-dashboard-postman-callback/c437ab0d-cb3b-4cc9-86db-b737a784858c
- Initial status: CREATE_COMPLETE / AVAILABLE. Executed after explicit user approval on 2026-11-09; stack reached UPDATE_COMPLETE.

The only source-template change adds https://oauth.pstmn.io/v1/browser-callback to DashboardUserPoolClient.CallbackURLs. The existing parameter-based callback remains http://localhost:5173/. DefaultRedirectURI and LogoutURLs remain localhost only. OAuth flows, scopes, branding, authentication, and all other resources are unchanged.

| Action | Logical ID | Type | Property | Replacement |
| --- | --- | --- | --- | --- |
| Modify | DashboardUserPoolClient | AWS::Cognito::UserPoolClient | CallbackURLs | False (RequiresRecreation: Never) |

Totals: 0 additions, 1 modification, 0 replacements, 0 deletions.

SAM build and sam validate --lint both passed with profile order-platform and region us-east-1. Deployed and proposed processed templates were compared: they differ only in this client's CallbackURLs. The proposed template retains the deployed code, schema, and workflow artifact locations, so rebuilding does not introduce unrelated artifact/code updates. Existing parameters use their previous values. No new artifact upload was needed; the change set was created directly from the existing packaged SAM template with only the callback list updated.

The callback is now live. Postman must continue to use Authorization Code with PKCE S256, dashboard client ID 6dpk8u9p1dka6aj5ean5g93fnn, and scopes openid email. The dashboard client does not allow REST scopes orders/read or orders/write. No frontend deployment, SNS subscriptions, workflow triggers, credentials disclosure, commit, or push occurred.

## Post-execution verification

The stack and DashboardUserPoolClient reached UPDATE_COMPLETE without deployment errors. Readback confirmed exactly both callbacks: http://localhost:5173/ and https://oauth.pstmn.io/v1/browser-callback. OAuth flows remain [code], scopes remain [email, openid], and OAuth client flows remain enabled. DefaultRedirectURI, LogoutURLs, identity providers, and explicit authentication flows match the pre-execution snapshot. The only changed client fields were CallbackURLs and the service-maintained LastModifiedDate.

Full managed-login branding readback matches the pre-execution snapshot, including branding ID 2dc802fa-f268-480b-81aa-0d02ec6bf5e7 and UseCognitoProvidedValues=true. No additional infrastructure changes were made. Ignored local evidence: .aws-sam/m6-callback-deployment-verification.json.
