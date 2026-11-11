# DVA-C02 gap study guide

This project supplies strong serverless integration practice, not complete exam coverage. Priorities reflect missing project experience, not predictions of question frequency. Validate exam scope/version against the [official guide](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02.html) before booking. All suggested hands-on changes require separate authorization; none are implemented here.

| Priority | Gap | Study objective and self-check |
| --- | --- | --- |
| 1 | Lambda versions, aliases and rollback | Explain mutable $LATEST versus immutable versions; callers must use the alias. Walk through Bootstrap, then a new-code 10%/five-minute release. Distinguish CodeDeploy routing rollback from CloudFormation rollback and irreversible data effects. Why do passing tests or no traffic not prove a healthy canary? |
| 1 | Tracing and application health | Compare CloudTrail API audit, CloudWatch logs/metrics/alarms and X-Ray sampled traces. Explain why caught HTTP 400/500 responses can leave Lambda Errors at zero. Design an EMF or metric-filter business metric with bounded dimensions; orderId belongs in logs, not a high-cardinality metric dimension. |
| 1 | DynamoDB beyond GetItem | Compare Query/Scan, partition/sort keys, GSI/LSI access patterns and consistency support. Study pagination, conditional writes, transactions, TTL, hot partitions and throttling. Design a customer-orders query without scanning the table; choose an index and explain consistency implications. |
| 1 | IAM and tenant authorization | Work through identity/resource policies, explicit denies, role trust, STS AssumeRole, permissions boundaries and PassRole. Separate OAuth scopes from ownership checks. Explain how a valid user's known-order-ID request could violate tenancy today, and how to enforce ownership without trusting request-body customerId. |
| 2 | Reliability and messaging variants | Compare SQS Standard/FIFO, visibility timeout, receive count, DLQ/redrive, partial batch failures, Lambda async retries/destinations and SNS filtering. Trace the current update-then-PutEvents crash gap; propose an outbox or reconciliation design. Do not label every failure queue a Lambda DLQ. |
| 2 | Performance and concurrency | Distinguish reserved concurrency, provisioned concurrency, initialization and invocation duration. Reason about SDK connection reuse, memory/CPU tradeoffs, timeout budgets and backpressure. Explain what IteratorAge, queue age, throttles and p95 latency each reveal. No load-test/tuning result is established by this project. |
| 2 | Caching and private dependencies | Study application caching, ElastiCache/DAX tradeoffs, invalidation and stale reads. Explain Lambda access to a private database through VPC networking, security groups, endpoints/NAT and connection management. Advanced network design is a separate specialty; focus on developer connectivity decisions. |
| 2 | Configuration and secrets lifecycle | Compare environment variables, Secrets Manager, Systems Manager Parameter Store and AppConfig. Study secret rotation versus encryption-key rotation, caching/refresh behavior and safe config rollout. This project stores a signing secret but does not demonstrate automated application-secret rotation. |
| 2 | Cross-account security and encryption | Explain how role trust, IAM policy, bucket policy and KMS key policy interact. Study encryption context, envelope encryption, client-side versus server-side encryption and certificate management. Identify why an S3 allow alone may not permit SSE-KMS download. |
| 3 | Broader deployment/service choices | Read scenario comparisons for container images/ECR, ECS, Elastic Beanstalk, Amplify and Kinesis; these are not deployed here. Compare artifact formats, environment promotion, stages/custom domains, integration testing and blue/green/canary/rolling strategies. Follow the current guide's service/task scope rather than memorizing every AWS product. |

## Practical study order

1. Draw the order lifecycle from memory, naming the authentication mechanism, service role, retry owner and failure signal at every hop.
2. Rehearse the four highest-priority scenarios above. Use existing code/tests and the [Phase 2 plan](MILESTONE_8_PHASE_2_PLAN.md) without executing deployment commands.
3. Design two DynamoDB indexes and three least-privilege policy examples on paper; explain rejected alternatives.
4. Use timed, legitimate practice questions. For every wrong answer, record the service behavior, misleading clue and primary AWS documentation that settles it. Avoid exam dumps.
5. Separately plan hands-on canary rollback, active tracing and custom-metric/alert exercises. Reconcile the unfinished Phase 2 guard/configuration boundary before preparing X-Ray infrastructure changes.

## Five questions you should answer confidently

- A valid API token can read someone else's order ID: which authorization check is missing?
- The API returns 500 but Lambda Errors is zero: what happened, and what additional signal should be monitored?
- An order is PROCESSED but no notification exists: why can the current conditional-update design still lose publication?
- A canary succeeds without candidate-version traffic: what evidence is missing, and what action should the operator take?
- CloudTrail has no Lambda Invoke record in Event History: how do management events differ from data events and application logs?

Primary scope references: [Development](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain1.html), [Security](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain2.html), [Deployment](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain3.html), [Troubleshooting and Optimization](https://docs.aws.amazon.com/aws-certification/latest/developer-associate-02/developer-associate-02-domain4.html). Domain tasks cover these development, security, release, observability and optimization skills; not every listed service requires a new project deployment.
