"""Render optional read-path deployment strategies. Never calls AWS or deploys."""
import argparse
import copy
import json
from pathlib import Path
from samcli.yamlhelper import yaml_dump, yaml_parse

STRATEGIES = ('None', 'Bootstrap', 'AllAtOnce', 'Canary10Percent5Minutes', 'Linear10PercentEvery1Minute')
EXTRA_RESOURCES = {'ReadDeploymentRole', 'ReadAliasErrors', 'ReadAliasThrottles', 'ReadApi5xx'}


def release_strategy(path):
    config = json.loads(Path(path).read_text(encoding='utf-8'))
    mode = config.get('strategy')
    expected = {'strategy': mode, 'function': 'GetOrderFunction', 'alias': 'live',
                'requiresExistingAlias': mode == 'Canary10Percent5Minutes'}
    if mode not in ('Bootstrap', 'Canary10Percent5Minutes') or config != expected:
        raise ValueError('Invalid Phase 2 release configuration')
    return mode

def render(template, strategy):
    if strategy not in STRATEGIES:
        raise ValueError('Unsupported deployment strategy')
    result = copy.deepcopy(template)
    if strategy == 'None':
        return result
    props = result['Resources']['GetOrderFunction']['Properties']
    props['AutoPublishAlias'] = 'live'
    props['AutoPublishAliasAllProperties'] = True
    if strategy == 'Bootstrap':
        return result
    alarms = []
    for logical, metric in [('ReadAliasErrors', 'Errors'), ('ReadAliasThrottles', 'Throttles')]:
        name = 'errors' if metric == 'Errors' else 'throttles'
        result['Resources'][logical] = {
            'Type': 'AWS::CloudWatch::Alarm', 'Properties': {
                'AlarmName': {'Fn::Sub': '${AWS::StackName}-read-alias-' + name},
                'AlarmDescription': 'Stop a read-alias deployment on observed ' + metric.lower(),
                'Namespace': 'AWS/Lambda', 'MetricName': metric,
                'Dimensions': [
                    {'Name': 'FunctionName', 'Value': {'Ref': 'GetOrderFunction'}},
                    {'Name': 'Resource', 'Value': {'Fn::Sub': '${GetOrderFunction}:live'}},
                ],
                'Statistic': 'Sum', 'Period': 60, 'EvaluationPeriods': 1,
                'DatapointsToAlarm': 1, 'Threshold': 1,
                'ComparisonOperator': 'GreaterThanOrEqualToThreshold',
                'TreatMissingData': 'notBreaching', 'ActionsEnabled': True,
            },
        }
        alarms.append({'Ref': logical})
    # A handler can return HTTP 500 without raising a Lambda invocation error.
    result['Resources']['ReadApi5xx'] = {
        'Type': 'AWS::CloudWatch::Alarm', 'Properties': {
            'AlarmName': {'Fn::Sub': '${AWS::StackName}-read-alias-api-5xx'},
            'AlarmDescription': 'Guard deployment against API 5xx, including handled errors; covers all API routes',
            'Namespace': 'AWS/ApiGateway', 'MetricName': '5xx',
            'Dimensions': [{'Name': 'ApiId', 'Value': {'Ref': 'OrdersApi'}}],
            'Statistic': 'Sum', 'Period': 60, 'EvaluationPeriods': 1, 'DatapointsToAlarm': 1,
            'Threshold': 1, 'ComparisonOperator': 'GreaterThanOrEqualToThreshold',
            'TreatMissingData': 'notBreaching', 'ActionsEnabled': True,
        },
    }
    alarms.append({'Ref': 'ReadApi5xx'})
    result['Resources']['ReadDeploymentRole'] = {
        'Type': 'AWS::IAM::Role', 'Properties': {
            'PermissionsBoundary': {'Fn::Sub': 'arn:${AWS::Partition}:iam::${AWS::AccountId}:policy/${AWS::StackName}-read-deployment-boundary'},
            'AssumeRolePolicyDocument': {'Version': '2012-10-17', 'Statement': [{
                'Effect': 'Allow', 'Principal': {'Service': 'codedeploy.amazonaws.com'},
                'Action': 'sts:AssumeRole',
            }]},
            'Policies': [{'PolicyName': 'ShiftReadAliasOnly', 'PolicyDocument': {
                'Version': '2012-10-17', 'Statement': [
                    {'Effect': 'Allow', 'Action': ['lambda:GetAlias', 'lambda:UpdateAlias', 'lambda:GetProvisionedConcurrencyConfig'],
                     'Resource': {'Fn::Sub': '${GetOrderFunction.Arn}:live'}},
                    {'Effect': 'Allow', 'Action': 'cloudwatch:DescribeAlarms',
                     'Resource': [{'Fn::GetAtt': [name, 'Arn']} for name in ['ReadAliasErrors', 'ReadAliasThrottles', 'ReadApi5xx']]},
                ],
            }}],
        },
    }
    props['DeploymentPreference'] = {
        'Type': strategy, 'Role': {'Fn::GetAtt': ['ReadDeploymentRole', 'Arn']}, 'Alarms': alarms,
    }
    return result

def normalize_local_paths(template, source):
    """Rendered files live under .aws-sam; preserve paths relative to the source template."""
    result = copy.deepcopy(template)
    for props, key in [(result['Globals']['Function'], 'CodeUri')] + [
        (r.get('Properties', {}), k)
        for r in result['Resources'].values() for k in ['CodeUri', 'DefinitionUri', 'DefinitionS3Location']
        if k in r.get('Properties', {})
    ]:
        value = props.get(key)
        if isinstance(value, str) and not value.startswith('s3://'):
            props[key] = str((source.parent / value).resolve())
    return result

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--template', type=Path, default=Path('template.yaml'))
    parser.add_argument('--strategy', choices=STRATEGIES, default='None')
    parser.add_argument('--release-config', type=Path)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if args.release_config:
        args.strategy = release_strategy(args.release_config)
    source = args.template.resolve()
    template = yaml_parse(source.read_text(encoding='utf-8-sig'))
    result = normalize_local_paths(render(template, args.strategy), source)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(yaml_dump(result), encoding='utf-8')
    print('Rendered optional strategy:', args.strategy, '(local only)')

if __name__ == '__main__':
    main()
