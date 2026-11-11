import copy
import json
import tempfile
import unittest
from pathlib import Path
from samcli.yamlhelper import yaml_parse
from ci.render_template import render, normalize_local_paths, STRATEGIES, EXTRA_RESOURCES
from ci.prepare_release import guard
from ci.finalize_artifact import finalize

ROOT = Path(__file__).resolve().parents[2]

class ReleaseSafetyTests(unittest.TestCase):
    def setUp(self):
        self.base = yaml_parse((ROOT / 'template.yaml').read_text(encoding='utf-8-sig'))

    def test_default_does_not_change_existing_template(self):
        self.assertEqual(self.base, render(self.base, 'None'))
        guard(self.base, self.base, 'None')

    def test_bootstrap_changes_only_read_function_and_does_not_shift_traffic(self):
        out = render(self.base, 'Bootstrap')
        self.assertEqual(self.base['Resources'].keys(), out['Resources'].keys())
        changes = [n for n in self.base['Resources'] if self.base['Resources'][n] != out['Resources'][n]]
        self.assertEqual(['GetOrderFunction'], changes)
        self.assertEqual('live', out['Resources']['GetOrderFunction']['Properties']['AutoPublishAlias'])
        self.assertNotIn('DeploymentPreference', out['Resources']['GetOrderFunction']['Properties'])

    def test_every_shift_mode_uses_same_alias_alarms_and_narrow_role(self):
        for mode in STRATEGIES[2:]:
            out = render(self.base, mode); p = out['Resources']['GetOrderFunction']['Properties']
            self.assertEqual(mode, p['DeploymentPreference']['Type'])
            self.assertEqual('live', p['AutoPublishAlias'])
            self.assertEqual(EXTRA_RESOURCES, set(out['Resources']) - set(self.base['Resources']))
            self.assertEqual(3, len(p['DeploymentPreference']['Alarms']))
            self.assertNotIn('Hooks', p['DeploymentPreference'])
            alarm = out['Resources']['ReadAliasErrors']['Properties']
            self.assertEqual('AWS/Lambda', alarm['Namespace']); self.assertEqual(1, alarm['Threshold'])
            self.assertEqual({'Fn::Sub': '${GetOrderFunction}:live'}, alarm['Dimensions'][1]['Value'])
            self.assertEqual('5xx', out['Resources']['ReadApi5xx']['Properties']['MetricName'])
            self.assertEqual([{'Name': 'ApiId', 'Value': {'Ref': 'OrdersApi'}}], out['Resources']['ReadApi5xx']['Properties']['Dimensions'])
            policy = out['Resources']['ReadDeploymentRole']['Properties']['Policies'][0]['PolicyDocument']
            self.assertTrue(out['Resources']['ReadDeploymentRole']['Properties']['PermissionsBoundary']['Fn::Sub'].endswith('-read-deployment-boundary'))
            self.assertEqual({'Fn::Sub': '${GetOrderFunction.Arn}:live'}, policy['Statement'][0]['Resource'])
            self.assertNotIn('lambda:InvokeFunction', policy['Statement'][0]['Action'])

    def test_bootstrap_required_before_a_shift_and_alias_cannot_be_removed(self):
        with self.assertRaisesRegex(ValueError, 'Bootstrap'):
            guard(self.base, self.base, 'Canary10Percent5Minutes')
        bootstrap = render(self.base, 'Bootstrap')
        guard(self.base, bootstrap, 'Canary10Percent5Minutes')
        with self.assertRaisesRegex(ValueError, 'Removing'):
            guard(self.base, bootstrap, 'None')
        deployed = render(self.base, 'Canary10Percent5Minutes')
        with self.assertRaisesRegex(ValueError, 'Removing'):
            guard(self.base, deployed, 'Bootstrap')

    def test_guard_rejects_data_changes_extra_resources_and_other_aliases(self):
        for change in ['bucket', 'extra', 'other-alias', 'function-config', 'outputs']:
            altered = copy.deepcopy(self.base)
            if change == 'bucket': altered['Resources']['OrdersTable']['Properties']['TableName'] = 'unexpected'
            if change == 'extra': altered['Resources']['Unexpected'] = {'Type': 'AWS::S3::Bucket'}
            if change == 'other-alias': altered['Resources']['CreateOrderFunction']['Properties']['AutoPublishAlias'] = 'unexpected'
            if change == 'function-config': altered['Resources']['GetOrderFunction']['Properties']['Timeout'] = 100
            if change == 'outputs': altered['Outputs']['Unexpected'] = {'Value': 'not-reviewed'}
            with self.assertRaises(ValueError, msg=change): guard(altered, self.base, 'None')

    def test_code_artifact_location_changes_are_allowed(self):
        deployed = copy.deepcopy(self.base)
        deployed['Resources']['GetOrderFunction']['Properties']['CodeUri'] = 's3://old-artifact/code.zip'
        guard(self.base, deployed, 'None')

    def test_unknown_strategy_fails_closed(self):
        with self.assertRaises(ValueError): render(self.base, 'InstantCanary')

    def test_rendered_paths_still_point_to_the_source_checkout(self):
        out = normalize_local_paths(self.base, ROOT / 'template.yaml')
        self.assertEqual(str(ROOT), out['Globals']['Function']['CodeUri'])
        self.assertEqual(str(ROOT / 'appsync/schema.graphql'), out['Resources']['OrderGraphqlSchema']['Properties']['DefinitionS3Location'])

    def test_artifact_allowlist_and_checksums_exclude_workspace_secrets(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for name in ['packaged.yaml', 'stack-configuration.json', 'review-summary.json']:
                (root / name).write_text('sample')
            (root / 'access-token.txt').write_text('test-only-should-not-archive')
            files = finalize(root)
            self.assertEqual(['packaged.yaml', 'stack-configuration.json', 'review-summary.json', 'checksums.sha256'], files)
            self.assertNotIn('access-token', (root / 'checksums.sha256').read_text())
            self.assertEqual(3, len((root / 'checksums.sha256').read_text().splitlines()))

if __name__ == '__main__':
    unittest.main()
