"""Code-only release guard. AWS calls are read-only; packaging is a separate buildspec step."""
import argparse
import copy
import json
import os
import re
import uuid
from pathlib import Path
import boto3
from samcli.yamlhelper import yaml_dump, yaml_parse
from ci.render_template import EXTRA_RESOURCES, STRATEGIES, normalize_local_paths, render, release_strategy


def preserve_other_functions(release, deployed, strategy):
    """Phase 2 packages new code only for GetOrder; shared Maven output must not update workers."""
    if strategy == 'None':
        return release
    for name, resource in release['Resources'].items():
        if resource['Type'] == 'AWS::Serverless::Function' and name != 'GetOrderFunction':
            old = deployed['Resources'][name]
            uri = old['Properties'].get('CodeUri', deployed.get('Globals', {}).get('Function', {}).get('CodeUri'))
            if not (isinstance(uri, dict) and 'Bucket' in uri and 'Key' in uri or isinstance(uri, str) and uri.startswith('s3://')):
                raise ValueError('Existing immutable S3 code artifact required: ' + name)
            resource['Properties']['CodeUri'] = copy.deepcopy(uri)
    # Bootstrap must establish the alias on the existing known-good code too.
    if strategy == 'Bootstrap':
        old = deployed['Resources']['GetOrderFunction']['Properties']
        uri = old.get('CodeUri', deployed.get('Globals', {}).get('Function', {}).get('CodeUri'))
        if not (isinstance(uri, dict) and 'Bucket' in uri and 'Key' in uri or isinstance(uri, str) and uri.startswith('s3://')):
            raise ValueError('Existing immutable S3 code artifact required: GetOrderFunction')
        release['Resources']['GetOrderFunction']['Properties']['CodeUri'] = copy.deepcopy(uri)
    return release

def baseline_resource(resource, read_function=False):
    result = copy.deepcopy(resource)
    result.pop('Metadata', None)
    props = result.get('Properties', {})
    for name in ['CodeUri', 'DefinitionUri', 'DefinitionS3Location'] + (['AutoPublishAlias', 'AutoPublishAliasAllProperties', 'DeploymentPreference'] if read_function else []):
        props.pop(name, None)
    return result

def guard(desired, deployed, strategy):
    if strategy not in STRATEGIES:
        raise ValueError('Unsupported strategy')
    old = deployed['Resources']; new = desired['Resources']
    if set(old) - EXTRA_RESOURCES != set(new):
        raise ValueError('Infrastructure additions/deletions require a separate reviewed release')
    old_props = old['GetOrderFunction']['Properties']
    alias_exists = old_props.get('AutoPublishAlias') == 'live'
    if strategy in STRATEGIES[2:] and not alias_exists:
        raise ValueError('Bootstrap live alias in a separately approved first deployment')
    if alias_exists and strategy == 'None':
        raise ValueError('Removing an established alias is not a code-only release')
    if old_props.get('DeploymentPreference') and strategy == 'Bootstrap':
        raise ValueError('Removing CodeDeploy resources is not a code-only release')
    if alias_exists and strategy == 'Bootstrap':
        raise ValueError('Bootstrap is first adoption only; alias already exists')
    for name in new:
        if baseline_resource(new[name], name == 'GetOrderFunction') != baseline_resource(old[name], name == 'GetOrderFunction'):
            raise ValueError('Existing infrastructure/configuration changed: ' + name)
    for key in ['Globals', 'Rules', 'Parameters', 'Outputs', 'Conditions', 'Transform', 'AWSTemplateFormatVersion']:
        a = copy.deepcopy(desired.get(key)); b = copy.deepcopy(deployed.get(key))
        if key == 'Globals':
            a.get('Function', {}).pop('CodeUri', None); b.get('Function', {}).pop('CodeUri', None)
        if a != b:
            raise ValueError('Non-code template section changed: ' + key)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--template', type=Path, default=Path('template.yaml'))
    parser.add_argument('--strategy', choices=STRATEGIES, default=os.environ.get('DEPLOYMENT_STRATEGY', 'None'))
    parser.add_argument('--release-config', type=Path)
    parser.add_argument('--stack', default=os.environ.get('TARGET_STACK_NAME', 'aws-order-platform-dev'))
    parser.add_argument('--region', default=os.environ.get('AWS_DEFAULT_REGION', 'us-east-1'))
    parser.add_argument('--output-dir', type=Path, default=Path('.aws-sam/release'))
    args = parser.parse_args()
    if args.release_config:
        args.strategy = release_strategy(args.release_config)
    if args.strategy not in os.environ.get('ALLOWED_DEPLOYMENT_STRATEGIES', ','.join(STRATEGIES)).split(','):
        raise ValueError('Strategy not authorized for this CI/CD phase')
    if args.region != 'us-east-1':
        raise ValueError('This project must use us-east-1')
    revision = os.environ.get('CODEBUILD_RESOLVED_SOURCE_VERSION', '')
    if not re.fullmatch(r'[a-fA-F0-9]{40,64}', revision):
        raise ValueError('A full immutable Git source revision is required')
    cloud = boto3.Session(region_name=args.region).client('cloudformation')
    stack = cloud.describe_stacks(StackName=args.stack)['Stacks'][0]
    if stack['StackStatus'] not in ['CREATE_COMPLETE', 'UPDATE_COMPLETE', 'UPDATE_ROLLBACK_COMPLETE']:
        raise ValueError('Target stack must already exist and be stable')
    original = cloud.get_template(StackName=args.stack, TemplateStage='Original')['TemplateBody']
    deployed = yaml_parse(original) if isinstance(original, str) else original
    source = args.template.resolve(); desired = yaml_parse(source.read_text(encoding='utf-8-sig'))
    guard(desired, deployed, args.strategy)
    release = preserve_other_functions(normalize_local_paths(render(desired, args.strategy), source), deployed, args.strategy)
    # A code-only pipeline does not silently replace ASL or GraphQL schema artifacts.
    for logical, field in [('OrderWorkflow', 'DefinitionUri'), ('OrderGraphqlSchema', 'DefinitionS3Location')]:
        release['Resources'][logical]['Properties'][field] = deployed['Resources'][logical]['Properties'][field]
    parameters = {x['ParameterKey']: x['ParameterValue'] for x in stack.get('Parameters', [])}
    if set(parameters) - {'DashboardCallbackUrl', 'CognitoDomainPrefix'}:
        raise ValueError('New/secret parameters require explicit review; refusing to export them')
    args.output_dir.mkdir(parents=True, exist_ok=True)
    (args.output_dir / 'strategy.yaml').write_text(yaml_dump(release), encoding='utf-8')
    (args.output_dir / 'stack-configuration.json').write_text(json.dumps({'Parameters': parameters}, indent=2))
    summary = {'targetStack': args.stack, 'region': args.region, 'strategy': args.strategy,
               'sourceRevision': revision, 'releaseId': str(uuid.uuid4()),
               'previousCodeArtifacts': {name: resource['Properties'].get('CodeUri', deployed.get('Globals', {}).get('Function', {}).get('CodeUri'))
                                         for name, resource in deployed['Resources'].items() if resource['Type'] == 'AWS::Serverless::Function'},
               'previousReadAliasConfiguration': {name: old_value for name, old_value in deployed['Resources']['GetOrderFunction']['Properties'].items()
                                                  if name in ['AutoPublishAlias', 'DeploymentPreference']},
               'releaseScope': 'Existing Lambda code plus optional GetOrder live alias/CodeDeploy resources only',
               'schemaAndWorkflowArtifactsPreserved': True,
               'requiresManualChangeSetReview': True}
    (args.output_dir / 'review-summary.json').write_text(json.dumps(summary, indent=2))
    print('Read-only release guard passed; no change set or deployment was created.')

if __name__ == '__main__':
    main()
