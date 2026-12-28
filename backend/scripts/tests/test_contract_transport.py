"""실제 루프백 HTTP에서 redirect가 원래 API 상태를 숨기지 못하는지 검사한다."""
import json
from pathlib import Path
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from api_contract import ApiContract, ContractViolation
from verify_api_contract import Client

ROOT = Path(__file__).resolve().parents[3]


class ContractTransportTests(unittest.TestCase):
    def test_redirect_is_rejected_without_following_or_recording_coverage(self):
        visited = []

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                visited.append(self.path)
                if self.path == "/api/v1/rooms":
                    self.send_response(302)
                    self.send_header("Location", "/redirected")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                else:
                    body = json.dumps({"content": [], "page": 0, "size": 20, "totalElements": 0}).encode()
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)

        server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        server.daemon_threads = True
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            contract = ApiContract(ROOT / "docs/api.yaml")
            client = Client(f"http://127.0.0.1:{server.server_port}", contract, [])
            with self.assertRaises(ContractViolation):
                client.request("get", "/api/v1/rooms", 200)
            self.assertEqual(visited, ["/api/v1/rooms"])
            self.assertEqual(contract.covered_operations, frozenset())
            self.assertEqual(client.response_count, 0)
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)


if __name__ == "__main__":
    unittest.main()
