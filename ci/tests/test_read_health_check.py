import base64
import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import MagicMock, patch
from ci.read_health_check import main


class ReadHealthCheckTests(unittest.TestCase):
    def test_authenticated_get_checks_order_without_printing_token(self):
        order = '1da44450-7525-4fc8-90ea-963a9f41443b'
        payload = base64.urlsafe_b64encode(json.dumps({'token_use': 'access', 'scope': 'orders/read', 'exp': 9000}).encode()).decode().rstrip('=')
        token = 'synthetic.' + payload + '.test-only'
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'synthetic-token.txt'
            path.write_text(token)
            response = io.BytesIO(json.dumps({'orderId': order, 'status': 'PROCESSED'}).encode())
            response.status = 200
            client = MagicMock()
            client.open.return_value.__enter__.return_value = response
            args = ['read-health', '--api-url', 'https://gjvzitg9u2.execute-api.us-east-1.amazonaws.com', '--order-id', order, '--duration', '1', '--token-file', str(path)]
            stdout = io.StringIO()
            with patch('sys.argv', args), patch('sys.stdout', stdout), patch('ci.read_health_check.urllib.request.build_opener', return_value=client), patch('ci.read_health_check.time.time', return_value=2000), patch('ci.read_health_check.time.monotonic', side_effect=[100, 100, 101, 101]), patch('ci.read_health_check.time.sleep'):
                main()
            request = client.open.call_args.args[0]
            self.assertEqual('GET', request.method)
            self.assertEqual('Bearer ' + token, request.get_header('Authorization'))
            self.assertIn('PASS', stdout.getvalue())
            self.assertNotIn(token, stdout.getvalue())

    def test_rejects_untrusted_host_before_reading_token(self):
        with patch('sys.argv', ['read-health', '--api-url', 'https://untrusted.invalid', '--order-id', '1da44450-7525-4fc8-90ea-963a9f41443b']), patch('sys.stderr', io.StringIO()), patch('pathlib.Path.read_text') as read:
            with self.assertRaises(SystemExit):
                main()
            read.assert_not_called()
