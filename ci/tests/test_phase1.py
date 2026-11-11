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
        self.assertEqual({'lambda:GetFunction', 'lambda:GetFunctionConfiguration', 'lambda:GetPolicy', 'lambda:UpdateFunctionCode', 's3:GetObject', 's3:GetObjectVersion'}, actions)
        self.assertEqual({'Ref': 'ApplicationFunctionArns'}, statements[0]['Resource'])

    def test_both_gates_push_detection_and_phase1_strategy_lock(self):
        t = phase1(); stages = t['Resources']['OrderPipeline']['Properties']['Stages']
        self.assertEqual('false', stages[0]['Actions'][0]['Configuration']['DetectChanges'])
        self.assertEqual('Manual', stages[2]['Actions'][0]['ActionTypeId']['Provider'])
        self.assertEqual('Manual', stages[4]['Actions'][0]['ActionTypeId']['Provider'])
        env = t['Resources']['BuildProject']['Properties']['Environment']['EnvironmentVariables']
        self.assertIn({'Name': 'ALLOWED_DEPLOYMENT_STRATEGIES', 'Value': 'None'}, env)
        self.assertEqual({'Fn::GetAtt': ['CloudFormationReleaseRole', 'Arn']}, stages[3]['Actions'][0]['Configuration']['RoleArn'])

if __name__ == '__main__':
    unittest.main()
