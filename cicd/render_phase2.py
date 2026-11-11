"""Offline support-stack upgrade from Phase 1. Never calls AWS."""
import copy
from pathlib import Path
from samcli.yamlhelper import yaml_dump
from cicd.render_phase1 import phase1


def phase2():
    t = copy.deepcopy(phase1())
    t['Description'] = 'Phase 2 manual-only GetOrder live alias Bootstrap and Canary; review before deployment'
    t['Parameters']['ReadFunctionArn'] = {
        'Type': 'String',
        'AllowedPattern': '^arn:aws:lambda:us-east-1:839325698735:function:aws-order-platform-dev-GetOrderFunction-[A-Za-z0-9]+$',
        'Description': 'Exact existing GetOrderFunction ARN; verify against application resources',
    }
    sub = lambda value: {'Fn::Sub': value}
    alarm = sub('arn:${AWS::Partition}:cloudwatch:${AWS::Region}:${AWS::AccountId}:alarm:${TargetStackName}-read-alias-*')
    alias = sub('${ReadFunctionArn}:live')
    app = sub('arn:${AWS::Partition}:codedeploy:${AWS::Region}:${AWS::AccountId}:application:${TargetStackName}-ServerlessDeploymentApplication-*')
    group = sub('arn:${AWS::Partition}:codedeploy:${AWS::Region}:${AWS::AccountId}:deploymentgroup:${TargetStackName}-ServerlessDeploymentApplication-*/${TargetStackName}-GetOrderFunctionDeploymentGroup-*')
    role = sub('arn:${AWS::Partition}:iam::${AWS::AccountId}:role/${TargetStackName}-ReadDeploymentRole-*')
    boundary_policy = {'Version': '2012-10-17', 'Statement': [
        {'Effect': 'Allow', 'Action': ['lambda:GetAlias', 'lambda:UpdateAlias', 'lambda:GetProvisionedConcurrencyConfig'], 'Resource': alias},
        {'Effect': 'Allow', 'Action': ['cloudwatch:DescribeAlarms'], 'Resource': alarm},
    ]}
    t['Resources']['ReadDeploymentBoundary'] = {
        'Type': 'AWS::IAM::ManagedPolicy', 'Condition': 'ProvisionPipeline', 'Properties': {
            'ManagedPolicyName': sub('${TargetStackName}-read-deployment-boundary'),
            'Description': 'Ceiling for CodeDeploy: exact read alias and its alarms only',
            'PolicyDocument': boundary_policy,
        },
    }
    policies = t['Resources']['CloudFormationReleaseRole']['Properties']['Policies']
    # Existing reads are retained; replace broad Phase 1 worker mutation grants.
    policies[0]['PolicyDocument']['Statement'][0]['Action'].remove('lambda:UpdateFunctionCode')
    prior = policies[1]['PolicyDocument']['Statement']
    policies[1]['PolicyDocument']['Statement'] = [prior[0],
        {'Effect': 'Allow', 'Action': ['apigateway:GET', 'apigateway:PUT', 'apigateway:PATCH'], 'Resource': 'arn:aws:apigateway:us-east-1::/apis/gjvzitg9u2'}]
    policies.append({'PolicyName': 'Phase2ReadAliasOnly', 'PolicyDocument': {'Version': '2012-10-17', 'Statement': [
        {'Effect': 'Allow', 'Action': ['lambda:UpdateFunctionCode', 'lambda:PublishVersion', 'lambda:ListVersionsByFunction', 'lambda:CreateAlias', 'lambda:ListAliases'], 'Resource': {'Ref': 'ReadFunctionArn'}},
        {'Effect': 'Allow', 'Action': ['lambda:GetAlias', 'lambda:UpdateAlias', 'lambda:DeleteAlias', 'lambda:GetPolicy', 'lambda:RemovePermission'], 'Resource': alias},
        {'Effect': 'Allow', 'Action': ['lambda:AddPermission'], 'Resource': alias, 'Condition': {'StringEquals': {'lambda:Principal': 'apigateway.amazonaws.com'}}},
        # Removing the old unqualified API permission during first alias adoption.
        {'Effect': 'Allow', 'Action': ['lambda:RemovePermission'], 'Resource': {'Ref': 'ReadFunctionArn'}},
        {'Effect': 'Allow', 'Action': ['lambda:AddPermission'], 'Resource': {'Ref': 'ReadFunctionArn'}, 'Condition': {'StringEquals': {'lambda:Principal': 'apigateway.amazonaws.com'}}},
        {'Effect': 'Allow', 'Action': ['lambda:GetFunction'], 'Resource': sub('${ReadFunctionArn}:*')},
        {'Effect': 'Allow', 'Action': ['cloudwatch:PutMetricAlarm', 'cloudwatch:DeleteAlarms', 'cloudwatch:DescribeAlarms', 'cloudwatch:TagResource', 'cloudwatch:UntagResource', 'cloudwatch:ListTagsForResource'], 'Resource': alarm},
        {'Effect': 'Allow', 'Action': ['iam:CreateRole'], 'Resource': role, 'Condition': {'StringEquals': {'iam:PermissionsBoundary': {'Ref': 'ReadDeploymentBoundary'}}}},
        {'Effect': 'Allow', 'Action': ['iam:GetRole', 'iam:DeleteRole', 'iam:PutRolePolicy', 'iam:DeleteRolePolicy', 'iam:GetRolePolicy', 'iam:ListRolePolicies', 'iam:ListAttachedRolePolicies', 'iam:TagRole', 'iam:UntagRole'], 'Resource': role},
        {'Effect': 'Allow', 'Action': ['iam:PassRole'], 'Resource': role, 'Condition': {'StringEquals': {'iam:PassedToService': 'codedeploy.amazonaws.com'}}},
        {'Effect': 'Allow', 'Action': ['codedeploy:CreateApplication', 'codedeploy:DeleteApplication', 'codedeploy:GetApplication', 'codedeploy:RegisterApplicationRevision'], 'Resource': app},
        {'Effect': 'Allow', 'Action': ['codedeploy:CreateDeploymentGroup', 'codedeploy:UpdateDeploymentGroup', 'codedeploy:DeleteDeploymentGroup', 'codedeploy:GetDeploymentGroup', 'codedeploy:CreateDeployment', 'codedeploy:GetDeployment', 'codedeploy:StopDeployment'], 'Resource': group},
        {'Effect': 'Allow', 'Action': ['codedeploy:TagResource', 'codedeploy:UntagResource', 'codedeploy:ListTagsForResource'], 'Resource': [app, group]},
        {'Effect': 'Allow', 'Action': ['codedeploy:GetDeploymentConfig'], 'Resource': sub('arn:${AWS::Partition}:codedeploy:${AWS::Region}:${AWS::AccountId}:deploymentconfig:CodeDeployDefault.LambdaCanary10Percent5Minutes')},
        # Permission-only operation has no resource-level authorization in AWS SAR.
        {'Effect': 'Allow', 'Action': ['codedeploy:CreateCloudFormationDeployment'], 'Resource': '*', 'Condition': {'StringEquals': {'aws:RequestedRegion': 'us-east-1'}}},
    ]}})
    env = t['Resources']['BuildProject']['Properties']['Environment']['EnvironmentVariables']
    next(x for x in env if x['Name'] == 'ALLOWED_DEPLOYMENT_STRATEGIES')['Value'] = 'Bootstrap,Canary10Percent5Minutes'
    variable = t['Resources']['OrderPipeline']['Properties']['Variables'][0]
    variable['DefaultValue'] = 'Bootstrap'
    variable['Description'] = 'Phase 2: Bootstrap first; Canary10Percent5Minutes only after verified live alias'
    return t


if __name__ == '__main__':
    Path('cicd/phase2.yaml').write_text(yaml_dump(phase2()), encoding='utf-8')
