"""Compose a standalone Phase 1 support stack, without any alias/CodeDeploy permissions."""
from pathlib import Path
from samcli.yamlhelper import yaml_parse, yaml_dump

def phase1():
    t = yaml_parse(Path('cicd/pipeline.yaml').read_text())
    t['Description'] = 'Phase 1 manual-only CI/CD support stack; existing application is not deployed by stack creation'
    t['Parameters']['ConnectionArn']['Default'] = 'arn:aws:codeconnections:us-east-1:839325698735:connection/92d8c55a-8b39-4dc2-b3d6-e6cbecd4fecf'
    del t['Parameters']['CloudFormationExecutionRoleArn']
    t['Parameters']['ApplicationFunctionArns'] = {'Type': 'CommaDelimitedList', 'Description': 'Exact eight existing application function ARNs; no wildcard'}
    def replace(value):
        if value == {'Ref': 'CloudFormationExecutionRoleArn'}:
            return {'Fn::GetAtt': ['CloudFormationReleaseRole', 'Arn']}
        if isinstance(value, dict): return {k: replace(v) for k, v in value.items()}
        if isinstance(value, list): return [replace(v) for v in value]
        return value
    t = replace(t)
    sub = lambda text: {'Fn::Sub': text}
    # Exact existing dev resources: intentionally no stack-prefix wildcards.
    publisher = 'arn:aws:lambda:us-east-1:839325698735:function:aws-order-platform-dev-AppSyncPublisherFunction-4HgVYpdW0lcK'
    rule = 'arn:aws:events:us-east-1:839325698735:rule/aws-order-platform-dev-orders/aws-order-platform-dev-OrderDashboardRule-ZDWMx1KVtTjD'
    workflow_role = 'arn:aws:iam::839325698735:role/aws-order-platform-dev-OrderWorkflowRole-PIETEeMqFvbi'
    workflow = 'arn:aws:states:us-east-1:839325698735:stateMachine:aws-order-platform-dev-order-workflow'
    api = 'arn:aws:apigateway:us-east-1::/apis/gjvzitg9u2'
    t['Resources']['CloudFormationReleaseRole'] = {
        'Type': 'AWS::IAM::Role', 'Condition': 'ProvisionPipeline', 'Properties': {
            'AssumeRolePolicyDocument': {'Version': '2012-10-17', 'Statement': [{'Effect': 'Allow', 'Principal': {'Service': 'cloudformation.amazonaws.com'}, 'Action': 'sts:AssumeRole'}]},
            'Policies': [{'PolicyName': 'Phase1ExistingCodeOnly', 'PolicyDocument': {'Version': '2012-10-17', 'Statement': [
                {'Effect': 'Allow', 'Action': ['lambda:GetFunction', 'lambda:GetFunctionConfiguration', 'lambda:GetPolicy', 'lambda:UpdateFunctionCode'], 'Resource': {'Ref': 'ApplicationFunctionArns'}},
                {'Effect': 'Allow', 'Action': ['s3:GetObject', 's3:GetObjectVersion'], 'Resource': [
                    sub('arn:${AWS::Partition}:s3:::${DeploymentBucket}/releases/${TargetStackName}/*'),
                    sub('arn:${AWS::Partition}:s3:::${DeploymentBucket}/milestone-6/*'),
                    sub('arn:${AWS::Partition}:s3:::${DeploymentBucket}/milestone-7/*'),
                    sub('arn:${AWS::Partition}:s3:::${DeploymentBucket}/${TargetStackName}/*'),
                    sub('${PipelineArtifacts.Arn}/*'),
                ]},
                {'Effect': 'Allow', 'Action': ['cloudformation:CreateChangeSet'], 'Resource': sub('arn:${AWS::Partition}:cloudformation:${AWS::Region}:aws:transform/Serverless-2016-10-31')},
            ]}}],
        },
    }
    t['Resources']['CloudFormationReleaseRole']['Properties']['Policies'].append({
        'PolicyName': 'ReviewedExistingResourceUpdates',
        'PolicyDocument': {'Version': '2012-10-17', 'Statement': [
            {'Effect': 'Allow', 'Action': ['lambda:GetFunctionCodeSigningConfig', 'lambda:GetRuntimeManagementConfig', 'lambda:GetFunctionRecursionConfig', 'lambda:GetFunctionScalingConfig'], 'Resource': {'Ref': 'ApplicationFunctionArns'}},
            {'Effect': 'Allow', 'Action': ['lambda:AddPermission'], 'Resource': publisher, 'Condition': {'StringEquals': {'lambda:Principal': 'events.amazonaws.com'}}},
            {'Effect': 'Allow', 'Action': ['lambda:RemovePermission'], 'Resource': publisher},
            {'Effect': 'Allow', 'Action': ['events:DescribeRule', 'events:ListTargetsByRule', 'events:ListTagsForResource', 'events:PutRule', 'events:PutTargets', 'events:RemoveTargets'], 'Resource': rule},
            # Inline policy contents cannot be constrained by the role ARN scope.
            {'Effect': 'Allow', 'Action': ['iam:GetRole', 'iam:GetRolePolicy', 'iam:ListRolePolicies', 'iam:ListAttachedRolePolicies', 'iam:PutRolePolicy', 'iam:DeleteRolePolicy'], 'Resource': workflow_role},
            {'Effect': 'Allow', 'Action': ['iam:PassRole'], 'Resource': workflow_role, 'Condition': {'StringEquals': {'iam:PassedToService': 'states.amazonaws.com'}}},
            {'Effect': 'Allow', 'Action': ['states:DescribeStateMachine', 'states:ListTagsForResource', 'states:UpdateStateMachine'], 'Resource': workflow},
            {'Effect': 'Allow', 'Action': ['apigateway:GET', 'apigateway:PUT', 'apigateway:PATCH'], 'Resource': api},
        ]},
    })
    t['Resources']['CloudFormationReleaseRole']['Properties']['Policies'].append({
        'PolicyName': 'ExistingDependencyReads',
        'PolicyDocument': {'Version': '2012-10-17', 'Statement': [
            {'Effect': 'Allow', 'Action': ['iam:GetRole', 'iam:GetRolePolicy', 'iam:ListRolePolicies', 'iam:ListAttachedRolePolicies'], 'Resource': [
                'arn:aws:iam::839325698735:role/aws-order-platform-dev-' + name for name in [
                    'AppSyncPublisherRole-9WVyQxXWm9tm', 'AttachmentRole-zXiSi1NzvPzO',
                    'CreateRole-9oJ6H11EpDdR', 'GetRole-fhTcdTAPs1lW',
                    'NotificationRole-89VjxX7pmZyt', 'ProcessorRole-2kiAlV45JQYi',
                    'ValidationRole-xCiVjWjpkd9E', 'PaymentRole-vwMBHTmEbIQM',
                ]
            ]},
            {'Effect': 'Allow', 'Action': ['appsync:GetGraphqlApi', 'appsync:GetGraphqlApiEnvironmentVariables', 'appsync:ListTagsForResource'], 'Resource': 'arn:aws:appsync:us-east-1:839325698735:apis/hd33nabtkzg2fltoo3ccbucjdm'},
            {'Effect': 'Allow', 'Action': ['kms:DescribeKey', 'kms:GetKeyPolicy', 'kms:GetKeyRotationStatus', 'kms:ListResourceTags'], 'Resource': 'arn:aws:kms:us-east-1:839325698735:key/af585caf-1713-4ffd-87e8-bb2c8245c310'},
            {'Effect': 'Allow', 'Action': ['dynamodb:DescribeTable'], 'Resource': 'arn:aws:dynamodb:us-east-1:839325698735:table/aws-order-platform-dev-Orders'},
            {'Effect': 'Allow', 'Action': ['sqs:GetQueueAttributes'], 'Resource': 'arn:aws:sqs:us-east-1:839325698735:aws-order-platform-dev-notifications'},
        ]},
    })
    t['Resources']['CloudFormationReleaseRole']['Properties']['Policies'].append({
        'PolicyName': 'CloudWatchLogGroupAttributeRead',
        'PolicyDocument': {'Version': '2012-10-17', 'Statement': [
            {'Effect': 'Allow', 'Action': ['logs:DescribeLogGroups'], 'Resource': '*'},
        ]},
    })
    t['Resources']['BuildProject']['Properties']['Environment']['EnvironmentVariables'].append({'Name': 'ALLOWED_DEPLOYMENT_STRATEGIES', 'Value': 'None'})
    t['Resources']['OrderPipeline']['Properties']['Variables'][0]['Description'] = 'Phase 1 permits None only; alias and CodeDeploy require a separately reviewed role upgrade'
    t['Outputs']['CloudFormationExecutionRoleArn'] = {'Condition': 'ProvisionPipeline', 'Value': {'Fn::GetAtt': ['CloudFormationReleaseRole', 'Arn']}}
    return t

if __name__ == '__main__':
    Path('cicd/phase1.yaml').write_text(yaml_dump(phase1()), encoding='utf-8')
