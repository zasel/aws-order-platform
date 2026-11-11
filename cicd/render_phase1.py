"""Compose a standalone Phase 1 support stack, without any alias/CodeDeploy permissions."""
from pathlib import Path
from samcli.yamlhelper import yaml_parse, yaml_dump

def phase1():
    t = yaml_parse(Path('cicd/pipeline.yaml').read_text())
    t['Description'] = 'Phase 1 manual-only CI/CD support stack; existing application is not deployed by stack creation'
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
            ]}}],
        },
    }
    t['Resources']['BuildProject']['Properties']['Environment']['EnvironmentVariables'].append({'Name': 'ALLOWED_DEPLOYMENT_STRATEGIES', 'Value': 'None'})
    t['Resources']['OrderPipeline']['Properties']['Variables'][0]['Description'] = 'Phase 1 permits None only; alias and CodeDeploy require a separately reviewed role upgrade'
    t['Outputs']['CloudFormationExecutionRoleArn'] = {'Condition': 'ProvisionPipeline', 'Value': {'Fn::GetAtt': ['CloudFormationReleaseRole', 'Arn']}}
    return t

if __name__ == '__main__':
    Path('cicd/phase1.yaml').write_text(yaml_dump(phase1()), encoding='utf-8')
