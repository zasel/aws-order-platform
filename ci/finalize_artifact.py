"""Write checksums for the explicit release artifact allowlist; never archive the workspace."""
import hashlib
import json
import os
import argparse
from pathlib import Path


def artifact_identity(uri):
    if isinstance(uri, str) and uri.startswith('s3://'):
        bucket, key = uri[5:].split('/', 1)
        return bucket, key, None
    if isinstance(uri, dict) and {'Bucket', 'Key'} <= uri.keys():
        return uri['Bucket'], uri['Key'], uri.get('Version')
    raise ValueError('Expected immutable packaged S3 code artifact')


def verify_phase2_package(template, summary):
    strategy = summary['strategy']
    if strategy == 'None':
        return
    previous = summary['previousCodeArtifacts']
    for name, resource in template['Resources'].items():
        if resource['Type'] != 'AWS::Serverless::Function':
            continue
        uri = resource['Properties'].get('CodeUri', template.get('Globals', {}).get('Function', {}).get('CodeUri'))
        changed = artifact_identity(uri) != artifact_identity(previous[name])
        if name != 'GetOrderFunction' and changed:
            raise ValueError('Phase 2 cannot update another function: ' + name)
        if name == 'GetOrderFunction':
            if strategy == 'Bootstrap' and changed:
                raise ValueError('Bootstrap must retain known-good GetOrder code')
            if strategy != 'Bootstrap' and not changed:
                raise ValueError('Canary requires a genuinely new immutable GetOrder code artifact')

def finalize(root):
    names = ['packaged.yaml', 'stack-configuration.json', 'review-summary.json']
    lines = [hashlib.sha256((root / name).read_bytes()).hexdigest() + '  ' + name for name in names]
    (root / 'checksums.sha256').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    return names + ['checksums.sha256']

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--upload-rollback-bundle', action='store_true')
    args = parser.parse_args()
    root = Path('.aws-sam/release')
    from samcli.yamlhelper import yaml_parse
    summary = json.loads((root / 'review-summary.json').read_text())
    verify_phase2_package(yaml_parse((root / 'packaged.yaml').read_text()), summary)
    names = finalize(root)
    if args.upload_rollback_bundle:
        import boto3
        summary = json.loads((root / 'review-summary.json').read_text())
        prefix = 'releases/' + summary['targetStack'] + '/rollback/' + summary['releaseId'] + '/'
        s3 = boto3.Session(region_name='us-east-1').client('s3')
        for name in names:
            s3.put_object(Bucket=os.environ['DEPLOYMENT_BUCKET'], Key=prefix + name,
                          Body=(root / name).read_bytes(), ServerSideEncryption='AES256', IfNoneMatch='*')
    print('Release checksums prepared for three explicit non-secret files.')

if __name__ == '__main__':
    main()
