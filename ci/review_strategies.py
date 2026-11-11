"""Offline SAM expansion audit. Does not use CloudFormation APIs or create a change set."""
import copy
import json
from pathlib import Path
from types import SimpleNamespace
from samcli.yamlhelper import yaml_parse
from samtranslator.parser.parser import Parser
from samtranslator.translator.translator import Translator
from ci.render_template import STRATEGIES, render

def expand(template):
    t = copy.deepcopy(template)
    t['Globals']['Function']['CodeUri'] = 's3://offline-audit-placeholder/immutable-code.zip'
    for resource in t['Resources'].values():
        p = resource.get('Properties', {})
        if resource['Type'] == 'AWS::Serverless::StateMachine':
            p['Definition'] = json.loads(Path(p.pop('DefinitionUri')).read_text())
        if resource['Type'] == 'AWS::AppSync::GraphQLSchema':
            p['Definition'] = Path(p.pop('DefinitionS3Location')).read_text()
    params = {n: p['Default'] for n, p in t.get('Parameters', {}).items() if 'Default' in p}
    # Translator only needs the region. Never discover credentials/config or contact AWS.
    return Translator({}, Parser(), boto_session=SimpleNamespace(region_name='us-east-1')).translate(t, params)['Resources']

def main():
    root = yaml_parse(Path('template.yaml').read_text(encoding='utf-8-sig'))
    baseline = expand(root); results = {}
    for mode in STRATEGIES:
        resources = expand(render(root, mode))
        added = sorted(set(resources) - set(baseline))
        removed = sorted(set(baseline) - set(resources))
        modified = sorted(n for n in baseline if baseline[n] != resources[n])
        assert not removed
        # Existing Lambda physical resources and code/configuration are unchanged in this semantic comparison.
        for n, r in baseline.items():
            if r['Type'] == 'AWS::Lambda::Function':
                assert r == resources[n], n
        if mode == 'None':
            assert not added and not modified
        else:
            aliases = [r for r in resources.values() if r['Type'] == 'AWS::Lambda::Alias']
            assert len(aliases) == 1 and aliases[0]['Properties']['Name'] == 'live'
            integration = resources['OrdersApi']['Properties']['Body']['paths']['/orders/{orderId}']['get']['x-amazon-apigateway-integration']
            assert 'Alias' in json.dumps(integration), 'API must invoke the alias for traffic splitting'
        if mode not in ['None', 'Bootstrap']:
            group = resources['GetOrderFunctionDeploymentGroup']['Properties']
            assert group['AutoRollbackConfiguration']['Enabled']
            assert set(group['AutoRollbackConfiguration']['Events']) == {'DEPLOYMENT_FAILURE', 'DEPLOYMENT_STOP_ON_ALARM', 'DEPLOYMENT_STOP_ON_REQUEST'}
            assert len(group['AlarmConfiguration']['Alarms']) == 3
            assert 'CodeDeployLambdaAliasUpdate' in aliases[0]['UpdatePolicy']
            assert 'CodeDeployServiceRole' not in resources, 'Use scoped role, not SAM default managed policy'
        results[mode] = {'additions': {n: resources[n]['Type'] for n in added}, 'modifications': modified,
                         'deletions': removed, 'existingLambdaFunctionDefinitionsUnchanged': True,
                         'replacementCaveat': 'Enabling the alias changes the existing Lambda invoke permission target; that permission is recreated, not the function or API.'}
    Path('.aws-sam/m8-strategy-review.json').write_text(json.dumps(results, indent=2))
    # Model the separately approved second release, with changed read code only.
    bootstrap = expand(render(root, 'Bootstrap'))
    canary_source = render(root, 'Canary10Percent5Minutes')
    canary_source['Resources']['GetOrderFunction']['Properties']['CodeUri'] = 's3://offline-audit-placeholder/new-read-code.zip'
    canary = expand(canary_source)
    for name, resource in bootstrap.items():
        if resource['Type'] == 'AWS::Lambda::Function' and name != 'GetOrderFunction':
            assert resource == canary[name], name
    old_versions = [n for n in bootstrap if bootstrap[n]['Type'] == 'AWS::Lambda::Version']
    assert all(bootstrap[n]['DeletionPolicy'] == 'Retain' for n in old_versions)
    phase2 = {'comparison': 'Canary with new read artifact versus completed Bootstrap',
              'additions': {n: canary[n]['Type'] for n in sorted(set(canary) - set(bootstrap))},
              'modifications': sorted(n for n in bootstrap.keys() & canary.keys() if bootstrap[n] != canary[n]),
              'removedLogicalResources': sorted(set(bootstrap) - set(canary)),
              'oldPhysicalVersionsRetained': old_versions,
              'otherSevenFunctionDefinitionsUnchanged': True}
    Path('.aws-sam/m8-phase2-transformation-review.json').write_text(json.dumps(phase2, indent=2))
    print(json.dumps(results, indent=2))
    print(json.dumps(phase2, indent=2))

if __name__ == '__main__':
    main()
