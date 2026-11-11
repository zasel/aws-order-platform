"""Write checksums for the explicit release artifact allowlist; never archive the workspace."""
import hashlib
import json
import os
import argparse
from pathlib import Path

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
