import copy
import json
import unittest
from pathlib import Path
from samcli.yamlhelper import yaml_parse
from ci.render_template import render, release_strategy
from ci.prepare_release import preserve_other_functions, guard
from ci.finalize_artifact import verify_phase2_package
from ci.review_strategies import expand
from cicd.render_phase2 import phase2
from cicd.render_phase1 import phase1

ROOT = Path(__file__).resolve().parents[2]


class Phase2Tests(unittest.TestCase):
    def setUp(self):
        self.base = yaml_parse((ROOT / 'template.yaml').read_text(encoding='utf-8-sig'))
        self.deployed = copy.deepcopy(self.base)
        for name, resource in self.deployed['Resources'].items():
            if resource['Type'] == 'AWS::Serverless::Function':
                resource['Properties']['CodeUri'] = {'Bucket': 'reviewed-artifacts', 'Key': name + '/old.zip'}

    def test_separate_release_configs(self):
        self.assertEqual('Bootstrap', release_strategy(ROOT / 'cicd/releases/bootstrap.json'))
        self.assertEqual('Canary10Percent5Minutes', release_strategy(ROOT / 'cicd/releases/canary.json'))

    def test_phase2_preserves_seven_artifacts_and_bootstrap_preserves_eight(self):
        previous = {n: r['Properties']['CodeUri'] for n, r in self.deployed['Resources'].items() if r['Type'] == 'AWS::Serverless::Function'}
        for strategy in ['Bootstrap', 'Canary10Percent5Minutes']:
            out = preserve_other_functions(render(self.base, strategy), self.deployed, strategy)
            for name in previous:
                if strategy == 'Bootstrap' or name != 'GetOrderFunction':
                    self.assertEqual(previous[name], out['Resources'][name]['Properties']['CodeUri'])
            if strategy != 'Bootstrap':
                out['Resources']['GetOrderFunction']['Properties']['CodeUri'] = 's3://reviewed-artifacts/new.zip'
            verify_phase2_package(out, {'strategy': strategy, 'previousCodeArtifacts': previous})
            if strategy != 'Bootstrap':
                out['Resources']['GetOrderFunction']['Properties']['CodeUri'] = previous['GetOrderFunction']
                with self.assertRaisesRegex(ValueError, 'genuinely new'):
                    verify_phase2_package(out, {'strategy': strategy, 'previousCodeArtifacts': previous})
            out['Resources']['NotificationFunction']['Properties']['CodeUri'] = 's3://reviewed-artifacts/unexpected.zip'
            with self.assertRaises(ValueError):
                verify_phase2_package(out, {'strategy': strategy, 'previousCodeArtifacts': previous})

    def test_offline_alias_routing_rollback_and_unchanged_integrations(self):
        base = expand(self.base)
        for strategy in ['Bootstrap', 'Canary10Percent5Minutes']:
            out = expand(render(self.base, strategy))
            self.assertFalse(set(base) - set(out))
            changed = {n for n in base if base[n] != out[n]}
            self.assertEqual({'OrdersApi', 'GetOrderFunctionGetOrderPermission'}, changed)
            integration = out['OrdersApi']['Properties']['Body']['paths']['/orders/{orderId}']['get']['x-amazon-apigateway-integration']
            self.assertIn('GetOrderFunctionAliaslive', json.dumps(integration))
            self.assertIn('GetOrderFunctionAliaslive', json.dumps(out['GetOrderFunctionGetOrderPermission']))
            alias = out['GetOrderFunctionAliaslive']
            self.assertEqual('live', alias['Properties']['Name'])
            if strategy == 'Bootstrap':
                self.assertNotIn('UpdatePolicy', alias)
                self.assertNotIn('ServerlessDeploymentApplication', out)
            else:
                group = out['GetOrderFunctionDeploymentGroup']['Properties']
                self.assertEqual({'Fn::Sub': ['CodeDeployDefault.Lambda${ConfigName}', {'ConfigName': 'Canary10Percent5Minutes'}]}, group['DeploymentConfigName'])
                self.assertEqual({'Enabled': True, 'Events': ['DEPLOYMENT_FAILURE', 'DEPLOYMENT_STOP_ON_ALARM', 'DEPLOYMENT_STOP_ON_REQUEST']}, group['AutoRollbackConfiguration'])
                self.assertEqual(3, len(group['AlarmConfiguration']['Alarms']))
                self.assertIn('CodeDeployLambdaAliasUpdate', alias['UpdatePolicy'])

    def test_support_iam_and_manual_boundaries(self):
        t = phase2()
        self.assertEqual(t, yaml_parse((ROOT / 'cicd/phase2.yaml').read_text(encoding='utf-8')))
        self.assertEqual(10, len(t['Resources']))
        old = phase1()['Resources']
        self.assertEqual({'ReadDeploymentBoundary'}, set(t['Resources']) - set(old))
        self.assertEqual({'BuildProject', 'CloudFormationReleaseRole', 'OrderPipeline'}, {n for n in old if old[n] != t['Resources'][n]})
        policies = t['Resources']['CloudFormationReleaseRole']['Properties']['Policies']
        statements = [s for p in policies for s in p['PolicyDocument']['Statement']]
        self.assertEqual({'logs:DescribeLogGroups', 'codedeploy:CreateCloudFormationDeployment'}, {a for s in statements if s['Resource'] == '*' for a in s['Action']})
        updates = [s for s in statements if 'lambda:UpdateFunctionCode' in s['Action']]
        self.assertEqual([{'Ref': 'ReadFunctionArn'}], [s['Resource'] for s in updates])
        self.assertNotIn('lambda:DeleteFunction', {a for s in statements for a in s['Action']})
        self.assertFalse({'events:PutTargets', 'states:UpdateStateMachine'} & {a for s in statements for a in s['Action']})
        create = next(s for s in statements if 'iam:CreateRole' in s['Action'])
        self.assertEqual({'Ref': 'ReadDeploymentBoundary'}, create['Condition']['StringEquals']['iam:PermissionsBoundary'])
        pipeline = t['Resources']['OrderPipeline']['Properties']
        self.assertFalse(pipeline['RestartExecutionOnUpdate'])
        stages = pipeline['Stages']
        self.assertEqual('false', stages[0]['Actions'][0]['Configuration']['DetectChanges'])
        self.assertEqual(['Manual', 'Manual'], [stages[i]['Actions'][0]['ActionTypeId']['Provider'] for i in [2, 4]])

    def test_bootstrap_cannot_be_repeated(self):
        with self.assertRaisesRegex(ValueError, 'already exists'):
            guard(self.base, render(self.base, 'Bootstrap'), 'Bootstrap')
