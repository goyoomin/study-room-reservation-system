"""백업 파일의 부분 기록·덮어쓰기·비밀 오류 유출을 실제 프로세스로 검사한다."""
import os
from pathlib import Path
import signal
import subprocess
import sys
import tempfile
import time
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from recovery_archive import write_archive


class RecoveryArchiveTests(unittest.TestCase):
    def command(self, code):
        return [sys.executable, "-c", code]

    def test_binary_archive_is_complete_and_private_even_with_permissive_umask(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "backup.dump"
            previous = os.umask(0)
            try:
                write_archive(path, self.command("import sys;sys.stdout.buffer.write(b'PGDMP\\x00\\xff')"), os.environ.copy())
            finally:
                os.umask(previous)
            self.assertEqual(path.read_bytes(), b"PGDMP\x00\xff")
            self.assertEqual(path.stat().st_mode & 0o777, 0o600)

    def test_existing_file_is_preserved_without_running_command(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "backup.dump"
            path.write_bytes(b"existing backup")
            with self.assertRaises(RuntimeError):
                write_archive(path, ["nonexistent-command"], {})
            self.assertEqual(path.read_bytes(), b"existing backup")

    def test_symlink_is_preserved_and_target_is_not_opened(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder) / "original"
            target.write_bytes(b"preserve")
            path = Path(folder) / "backup.dump"
            path.symlink_to(target)
            with self.assertRaises(RuntimeError):
                write_archive(path, ["nonexistent-command"], {})
            self.assertTrue(path.is_symlink())
            self.assertEqual(target.read_bytes(), b"preserve")

    def test_failed_dump_removes_partial_file_and_redacts_stderr_and_command(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "backup.dump"
            with self.assertRaises(RuntimeError) as error:
                write_archive(path, self.command("import sys;print('PGDMP');sys.stderr.write('private-canary');sys.exit(1)"), os.environ.copy())
            self.assertFalse(path.exists())
            self.assertNotIn("private-canary", str(error.exception))
            self.assertIsNone(error.exception.__cause__)

    def test_successful_command_with_wrong_archive_header_is_rejected_and_removed(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "backup.dump"
            with self.assertRaises(RuntimeError):
                write_archive(path, self.command("print('not an archive')"), os.environ.copy())
            self.assertFalse(path.exists())

    def test_sigterm_removes_partial_archive_before_exit(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "backup.dump"
            code = (
                "import signal,sys;from pathlib import Path;"
                "from verify_api_contract import _interrupted;from recovery_archive import write_archive;"
                "signal.signal(signal.SIGTERM,_interrupted);"
                "write_archive(Path(sys.argv[1]),[sys.executable,'-c',"
                "\"import sys,time;sys.stdout.buffer.write(b'PGDMP');sys.stdout.flush();time.sleep(30)\"],{})"
            )
            env = {**os.environ, "PYTHONPATH": str(Path(__file__).resolve().parents[1])}
            process = subprocess.Popen(self.command(code) + [str(path)], env=env, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            try:
                deadline = time.monotonic() + 5
                while not (path.exists() and path.stat().st_size >= 5):
                    if process.poll() is not None or time.monotonic() > deadline:
                        self.fail("백업 쓰기 시작을 확인하지 못했습니다.")
                    time.sleep(.02)
                process.send_signal(signal.SIGTERM)
                process.communicate(timeout=5)
                self.assertEqual(process.returncode, 143)
                self.assertFalse(path.exists())
            finally:
                if process.poll() is None:
                    process.kill()
                    process.communicate(timeout=5)


if __name__ == "__main__":
    unittest.main()
