"""Docker를 시작하지 않고 검사기 본체의 SIGTERM 정리 경계를 실제 자식 프로세스로 검증한다."""
from pathlib import Path
import os
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import unittest

ROOT = Path(__file__).resolve().parents[3]


class ContractLifecycleTests(unittest.TestCase):
    def test_sigterm_after_container_creation_cleans_only_owned_resource(self):
        with tempfile.TemporaryDirectory() as directory:
            fixture = Path(directory)
            scripts = fixture / "backend/scripts"
            scripts.mkdir(parents=True)
            (fixture / "docs").mkdir()
            (fixture / "backend/build/libs").mkdir(parents=True)
            (fixture / "backend/build/libs/studyroom-backend-0.1.0.jar").write_bytes(b"fixture")
            for name in ("api_contract.py", "verify_api_contract.py", "management_contract.py"):
                shutil.copyfile(ROOT / "backend/scripts" / name, scripts / name)
            shutil.copyfile(ROOT / "docs/api.yaml", fixture / "docs/api.yaml")
            shutil.copyfile(ROOT / "compose.yaml", fixture / "compose.yaml")
            bootstrap = r'''
import os, signal, sys
from pathlib import Path
sys.path.insert(0, str(Path.cwd() / "backend/scripts"))
import verify_api_contract as module
state = Path.cwd()
owned = None
def docker_boundary(args, **kwargs):
    global owned
    if args[:2] == ["docker", "run"]:
        owned = args[args.index("--name")+1]
        (state/"created").write_text(owned)
        (state/"ready").touch()
        signal.pause()
        raise AssertionError("SIGTERM 이후 본문 실행 금지")
    if args[:3] == ["docker", "ps", "-aq"]:
        assert args[-1] == "name=^/" + owned + "$"
        return "fixture-owned-container"
    if args[:4] == ["docker", "rm", "-f", "-v"]:
        assert args[4:] == [owned]
        (state/"created").unlink()
        return ""
    raise AssertionError("예상하지 못한 외부 명령")
module.run = docker_boundary
module.main()
'''
            process = subprocess.Popen([sys.executable, "-c", bootstrap], cwd=fixture,
                                       stdout=subprocess.PIPE, stderr=subprocess.PIPE, start_new_session=True)
            try:
                deadline = time.monotonic() + 10
                while not (fixture / "ready").exists():
                    if process.poll() is not None:
                        self.fail("검사기 준비 이전 종료")
                    if time.monotonic() >= deadline:
                        self.fail("검사기 준비 시간 초과")
                    time.sleep(.02)
                process.send_signal(signal.SIGTERM)
                process.communicate(timeout=15)
                self.assertFalse((fixture / "created").exists(), "SIGTERM에서 자기 컨테이너 정리를 실행해야 함")
                self.assertEqual(process.returncode, 128 + signal.SIGTERM)
            finally:
                if process.poll() is None:
                    os.killpg(process.pid, signal.SIGKILL)
                    process.communicate(timeout=5)


if __name__ == "__main__":
    unittest.main()
