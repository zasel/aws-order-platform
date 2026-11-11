import unittest
from cicd.render_phase1 import phase1

class Phase1Tests(unittest.TestCase):
    def test_phase1_is_reproducible_and_has_only_nine_support_resources(self):
        t = phase1()
        self.assertEqual(9, len(t['Resources']))
        for r in t['Resources'].values():
            self.assertEqual('ProvisionPipeline', r['Condition'])
            self.assertNotIn(r['Type'], ['AWS::Lambda::Function', 'AWS::Lambda::Alias', 'AWS::CodeDeploy::Application', 'AWS::IAM::ManagedPolicy'])

    def test_deployment_role_can_only_read_artifacts_and_update_exact_existing_code(self):
        role = phase1()['Resources']['CloudFormationReleaseRole']
        statements = role['Properties']['Policies'][0]['PolicyDocument']['Statement']
        actions = {a for st in statements for a in st['Action']}
        self.assertEqual({'lambda:GetFunction', 'lambda:GetFunctionConfiguration', 'lambda:GetPolicy', 'lambda:UpdateFunctionCode', 's3:GetObject', 's3:GetObjectVersion', 'cloudformation:CreateChangeSet'}, actions)
        self.assertEqual({'Ref': 'ApplicationFunctionArns'}, statements[0]['Resource'])
        self.assertEqual([{'Effect': 'Allow', 'Action': ['cloudformation:CreateChangeSet'], 'Resource': {'Fn::Sub': 'arn:${AWS::Partition}:cloudformation:${AWS::Region}:aws:transform/Serverless-2016-10-31'}}], [st for st in statements if 'cloudformation:CreateChangeSet' in st['Action']])

    def test_dependency_reads_do_not_allow_role_mutation_or_sensitive_values(self):
        statements = phase1()['Resources']['CloudFormationReleaseRole']['Properties']['Policies'][2]['PolicyDocument']['Statement']
        self.assertEqual(5, len(statements))
        self.assertEqual({'iam:GetRole', 'iam:GetRolePolicy', 'iam:ListRolePolicies', 'iam:ListAttachedRolePolicies'}, set(statements[0]['Action']))
        expected = {'arn:aws:iam::839325698735:role/aws-order-platform-dev-' + n for n in ['AppSyncPublisherRole-9WVyQxXWm9tm', 'AttachmentRole-zXiSi1NzvPzO', 'CreateRole-9oJ6H11EpDdR', 'GetRole-fhTcdTAPs1lW', 'NotificationRole-89VjxX7pmZyt', 'ProcessorRole-2kiAlV45JQYi', 'ValidationRole-xCiVjWjpkd9E', 'PaymentRole-vwMBHTmEbIQM']}
        self.assertEqual(expected, set(statements[0]['Resource']))
        self.assertEqual('arn:aws:appsync:us-east-1:839325698735:apis/hd33nabtkzg2fltoo3ccbucjdm', statements[1]['Resource'])
        self.assertEqual('arn:aws:kms:us-east-1:839325698735:key/af585caf-1713-4ffd-87e8-bb2c8245c310', statements[2]['Resource'])
        self.assertEqual({'appsync:GetGraphqlApi', 'appsync:GetGraphqlApiEnvironmentVariables', 'appsync:ListTagsForResource', 'kms:DescribeKey', 'kms:GetKeyPolicy', 'kms:GetKeyRotationStatus', 'kms:ListResourceTags'}, {a for st in statements[1:3] for a in st['Action']})
        self.assertEqual('arn:aws:dynamodb:us-east-1:839325698735:table/aws-order-platform-dev-Orders', statements[3]['Resource'])
        self.assertEqual(['dynamodb:DescribeTable'], statements[3]['Action'])
        self.assertEqual('arn:aws:sqs:us-east-1:839325698735:aws-order-platform-dev-notifications', statements[4]['Resource'])
        self.assertEqual(['sqs:GetQueueAttributes'], statements[4]['Action'])
        for st in statements:
            for resource in st['Resource'] if isinstance(st['Resource'], list) else [st['Resource']]:
                self.assertNotIn('*', resource)

    def test_cloudwatch_resource_wildcard_is_exactly_describe_log_groups(self):
        policies = phase1()['Resources']['CloudFormationReleaseRole']['Properties']['Policies']
        policy = next(p for p in policies if p['PolicyName'] == 'CloudWatchLogGroupAttributeRead')['PolicyDocument']
        self.assertEqual([{'Effect': 'Allow', 'Action': ['logs:DescribeLogGroups'], 'Resource': '*'}], policy['Statement'])
        wildcards = [(a, s['Resource']) for p in policies for s in p['PolicyDocument']['Statement'] for a in s['Action'] if s['Resource'] == '*']
        self.assertEqual([('logs:DescribeLogGroups', '*')], wildcards)

    def test_both_gates_push_detection_and_phase1_strategy_lock(self):
        t = phase1(); stages = t['Resources']['OrderPipeline']['Properties']['Stages']
        self.assertEqual('false', stages[0]['Actions'][0]['Configuration']['DetectChanges'])
        self.assertEqual('Manual', stages[2]['Actions'][0]['ActionTypeId']['Provider'])
        self.assertEqual('Manual', stages[4]['Actions'][0]['ActionTypeId']['Provider'])
        env = t['Resources']['BuildProject']['Properties']['Environment']['EnvironmentVariables']
        self.assertIn({'Name': 'ALLOWED_DEPLOYMENT_STRATEGIES', 'Value': 'None'}, env)
        self.assertEqual({'Fn::GetAtt': ['CloudFormationReleaseRole', 'Arn']}, stages[3]['Actions'][0]['Configuration']['RoleArn'])

    def test_reviewed_updates_are_scoped_and_permission_conditions_are_preserved(self):
        statements = phase1()['Resources']['CloudFormationReleaseRole']['Properties']['Policies'][1]['PolicyDocument']['Statement']
        self.assertEqual(8, len(statements))
        actions = {a: st for st in statements for a in st['Action']}
        self.assertEqual('events.amazonaws.com', actions['lambda:AddPermission']['Condition']['StringEquals']['lambda:Principal'])
        self.assertEqual('states.amazonaws.com', actions['iam:PassRole']['Condition']['StringEquals']['iam:PassedToService'])
        workflow_role = 'arn:aws:iam::839325698735:role/aws-order-platform-dev-OrderWorkflowRole-PIETEeMqFvbi'
        for action in ['iam:PassRole', 'iam:PutRolePolicy', 'iam:DeleteRolePolicy']:
            self.assertEqual(workflow_role, actions[action]['Resource'])
        self.assertEqual({'Ref': 'ApplicationFunctionArns'}, statements[0]['Resource'])
        self.assertEqual('arn:aws:lambda:us-east-1:839325698735:function:aws-order-platform-dev-AppSyncPublisherFunction-4HgVYpdW0lcK', actions['lambda:AddPermission']['Resource'])
        self.assertEqual(actions['lambda:AddPermission']['Resource'], actions['lambda:RemovePermission']['Resource'])
        self.assertEqual('arn:aws:events:us-east-1:839325698735:rule/aws-order-platform-dev-orders/aws-order-platform-dev-OrderDashboardRule-ZDWMx1KVtTjD', actions['events:PutTargets']['Resource'])
        self.assertEqual('arn:aws:states:us-east-1:839325698735:stateMachine:aws-order-platform-dev-order-workflow', actions['states:UpdateStateMachine']['Resource'])
        self.assertEqual('arn:aws:apigateway:us-east-1::/apis/gjvzitg9u2', actions['apigateway:PUT']['Resource'])
        for st in statements[1:]:
            self.assertNotIn('*', st['Resource'])
        self.assertFalse({'lambda:DeleteFunction', 'iam:CreateRole', 'iam:DeleteRole', 'apigateway:DELETE', 'states:DeleteStateMachine', 'events:DeleteRule'} & actions.keys())

if __name__ == '__main__':
    unittest.main()
