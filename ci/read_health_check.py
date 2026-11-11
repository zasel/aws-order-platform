"""Opt-in authenticated read traffic for a future approved deployment. Does not deploy.

Not executed by buildspec. Never prints tokens, HTTP bodies, or authorization headers.
"""
import argparse
import base64
import json
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--api-url', required=True)
    p.add_argument('--order-id', required=True)
    p.add_argument('--token-file', type=Path, default=Path('.aws-sam/access-token.txt'))
    p.add_argument('--duration', type=int, default=420)
    p.add_argument('--interval', type=float, default=1)
    args = p.parse_args()
    endpoint = urllib.parse.urlsplit(args.api_url)
    if endpoint.scheme != 'https' or endpoint.hostname != 'gjvzitg9u2.execute-api.us-east-1.amazonaws.com' or endpoint.path not in ('', '/') or endpoint.query or endpoint.fragment or endpoint.username or endpoint.port:
        p.error('Use the exact existing OrdersApi HTTPS endpoint')
    if str(uuid.UUID(args.order_id)) != args.order_id or not 1 <= args.duration <= 900 or args.interval < 0.5:
        p.error('Use a canonical sample order UUID, duration 1..900s and interval >= 0.5s')
    try:
        token = args.token_file.read_text(encoding='utf-8-sig').strip()
        if token.lower().startswith('bearer '):
            token = token[7:]
        part = token.split('.')[1]
        claims = json.loads(base64.urlsafe_b64decode(part + '=' * (-len(part) % 4)))
        if claims.get('token_use') != 'access' or 'orders/read' not in claims.get('scope', '').split() or claims['exp'] <= time.time() + args.duration + 30:
            raise ValueError()
    except Exception:
        p.error('Fresh access token with orders/read and sufficient lifetime required; values withheld')
    # Local expiry/scope preflight is not signature validation; API Gateway authenticates.
    url = args.api_url.rstrip('/') + '/orders/' + args.order_id
    client = urllib.request.build_opener(NoRedirect())
    end = time.monotonic() + args.duration
    count = 0
    while time.monotonic() < end:
        try:
            request = urllib.request.Request(url, headers={'Authorization': 'Bearer ' + token}, method='GET')
            with client.open(request, timeout=10) as response:
                payload = json.load(response)
                ok = response.status == 200 and payload.get('orderId') == args.order_id and payload.get('status') == 'PROCESSED'
        except Exception:
            ok = False
        count += 1
        print(json.dumps({'timestampUtc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()), 'request': count, 'result': 'PASS' if ok else 'FAIL'}), flush=True)
        if not ok:
            raise SystemExit('Health check failed. Operator must investigate; no deployment control action was taken.')
        time.sleep(min(args.interval, max(0, end - time.monotonic())))
    print('Read traffic complete. Successful samples do not guarantee canary defect detection.')


if __name__ == '__main__':
    main()
