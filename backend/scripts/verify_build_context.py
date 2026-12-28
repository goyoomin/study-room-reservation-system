"""Docker CLI의 실제 컨텍스트 tar에서 JAR 외 개인 파일의 제외를 검사한다.

가상 파일만 있는 임시 디렉터리와 loopback 수신기를 쓴다. 실제 Docker daemon에
접속하거나 이미지를 만들지 않는다. .dockerignore 텍스트를 재구현하지 않는다.
"""
import io
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import subprocess
import tarfile
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = Path(__file__).resolve().parents[2]
JAR = "build/libs/studyroom-backend-0.1.0.jar"


def main():
    captured = []

    class Capture(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *args):
            pass

        def reply(self, body=b"OK", head=False):
            self.send_response(200)
            self.send_header("API-Version", "1.53")
            self.send_header("OSType", "linux")
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            if not head:
                self.wfile.write(body)

        def do_HEAD(self):
            self.reply(head=True)

        def do_GET(self):
            if self.path.endswith("/version"):
                self.reply(json.dumps({"ApiVersion": "1.53", "Version": "29.6.2",
                                       "MinAPIVersion": "1.44", "Os": "linux"}).encode())
            else:
                self.reply()

        def do_POST(self):
            if self.headers.get("Transfer-Encoding", "").lower() == "chunked":
                chunks = []
                while True:
                    size = int(self.rfile.readline().split(b";", 1)[0].strip(), 16)
                    if not size:
                        while self.rfile.readline().strip():
                            pass
                        break
                    chunks.append(self.rfile.read(size))
                    if self.rfile.read(2) != b"\r\n":
                        raise RuntimeError("잘못된 chunk 경계")
                body = b"".join(chunks)
            else:
                body = self.rfile.read(int(self.headers["Content-Length"]))
            with tarfile.open(fileobj=io.BytesIO(body), mode="r:*") as archive:
                captured.append({str(PurePosixPath(entry.name)) for entry in archive if entry.isfile()})
            self.reply(b'{"stream":"context received\\n"}\n')

    with tempfile.TemporaryDirectory(prefix="studyroom-context-") as directory:
        context = Path(directory)
        for name in ("Dockerfile", ".dockerignore"):
            shutil.copyfile(ROOT / "backend" / name, context / name)
        # 내용은 고정 가상 canary다. 실제 사용자 파일/환경값은 읽지 않는다.
        for name in (JAR, ".env", "AGENTS.md", "src/main/private.java",
                     "build/libs/unexpected.jar", "build/tmp/container-check/private/settings.env",
                     "build/tmp/private.log", "build/classes/private.class"):
            path = context / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("fake-context-canary\n")
        server = ThreadingHTTPServer(("127.0.0.1", 0), Capture)
        server.daemon_threads = True
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        env = {key: value for key, value in os.environ.items()
               if key not in ("DOCKER_CONTEXT", "DOCKER_TLS_VERIFY", "DOCKER_CERT_PATH",
                               "DOCKER_API_VERSION", "DOCKER_HOST")}
        env.update(DOCKER_HOST=f"tcp://127.0.0.1:{server.server_port}", DOCKER_BUILDKIT="0")
        try:
            result = subprocess.run(["docker", "build", str(context)], env=env,
                                    capture_output=True, text=True, timeout=45)
            assert result.returncode == 0, "Docker CLI 컨텍스트 전송 실패: " + result.stderr
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)
    assert len(captured) == 1, "빌드 컨텍스트가 한 번 수신되어야 함"
    allowed = {"Dockerfile", ".dockerignore", JAR}
    extra = captured[0] - allowed
    assert not extra, "빌드 컨텍스트에 금지 파일 포함: " + ", ".join(sorted(extra))
    assert JAR in captured[0], "빌드 컨텍스트에 필수 JAR 누락"
    print("PASS: 실제 Docker CLI 컨텍스트에 필수 JAR 포함·개인 설정/소스/임시 로그/다른 JAR 제외")


if __name__ == "__main__":
    main()
