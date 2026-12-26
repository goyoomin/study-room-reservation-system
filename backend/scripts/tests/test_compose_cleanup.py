"""공용 Docker를 중단하지 않고 API 장애·정리 실패를 재현한다."""
import importlib
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))


class Clock:
    def __init__(self):
        self.now = 0

    def monotonic(self):
        return self.now

    def sleep(self, seconds):
        self.now += seconds


class DockerBoundary:
    """외부 API 경계만 대체하고 자원의 남음/제거 상태를 유지한다."""
    def __init__(self):
        self.containers = self.volumes = self.image = True
        self.unrelated = {"preview-db", "preview-volume", "base-image"}
        self.outage = 0
        self.permanent = self.drop_during_down = self.leave_volume = False
        self.down_error = self.image_error = False
        self.permission_denied = self.command_timeout = False

    def run(self, args, **kwargs):
        assert kwargs["env"]["DOCKER_HOST"] == "unix:///owned-test.sock"
        code, out, error = 0, "", ""
        if self.command_timeout:
            raise subprocess.TimeoutExpired(args, kwargs["timeout"])
        if self.permission_denied:
            code, error = 1, "failed to connect to the docker API: permission denied"
        elif self.permanent or self.outage:
            self.outage = max(0, self.outage - 1)
            code, error = 1, "failed to connect to the docker API: connection refused"
        elif args[:2] == ["docker", "compose"]:
            assert "down" in args and "--volumes" in args
            if self.drop_during_down:
                self.drop_during_down = False
                self.containers = False
                self.outage = 1
                code, error = 1, "Cannot connect to the Docker daemon"
            elif self.down_error:
                code, error = 1, "invalid Compose config test-secret"
            else:
                self.containers = False
                if not self.leave_volume:
                    self.volumes = False
        elif args[:3] == ["docker", "image", "rm"]:
            if self.image_error:
                code, error = 1, "image is used by another container"
            else:
                self.image = False
        elif args[:3] == ["docker", "image", "ls"]:
            out = "owned-image-id" if self.image else ""
        elif args[:3] == ["docker", "volume", "ls"]:
            assert "label=com.docker.compose.project=studyroom-app-check-012345abcdef" in args
            out = "owned-volume-id" if self.volumes else ""
        elif args[:2] == ["docker", "ps"]:
            assert "label=com.docker.compose.project=studyroom-app-check-012345abcdef" in args
            out = "owned-container-id" if self.containers else ""
        else:
            raise AssertionError("허용하지 않은 Docker 명령: " + repr(args))
        return subprocess.CompletedProcess(args, code, out, error)


class ComposeCleanupTests(unittest.TestCase):
    def setUp(self):
        try:
            self.module = importlib.import_module("compose_cleanup")
        except ModuleNotFoundError:
            self.fail("일시 Docker 연결 장애를 처리할 정리 함수가 아직 없습니다.")
        self.clock, self.docker = Clock(), DockerBoundary()
        self.project = "studyroom-app-check-012345abcdef"
        self.image = "studyroom-backend-check:012345abcdef"
        self.command = ["docker", "compose", "-p", self.project, "-f", "compose.yaml",
                        "--env-file", "settings.env"]

    def cleanup(self, **kwargs):
        with patch.object(self.module.subprocess, "run", self.docker.run), \
             patch.object(self.module, "monotonic", self.clock.monotonic), \
             patch.object(self.module, "sleep", self.clock.sleep):
            return self.module.cleanup_compose_test(
                self.command, self.project, self.image,
                env={"DOCKER_HOST": "unix:///owned-test.sock"}, timeout_seconds=3, **kwargs)

    def assert_owned_removed(self):
        self.assertFalse(self.docker.containers)
        self.assertFalse(self.docker.volumes)
        self.assertFalse(self.docker.image)
        self.assertEqual(self.docker.unrelated, {"preview-db", "preview-volume", "base-image"})

    def test_healthy_cleanup_removes_only_own_resources(self):
        self.cleanup()
        self.assert_owned_removed()

    def test_temporary_api_loss_recovers_and_removes_resources(self):
        self.docker.outage = 2
        self.cleanup()
        self.assert_owned_removed()
        self.assertGreater(self.clock.now, 0)

    def test_partial_down_can_be_repeated_after_api_recovers(self):
        self.docker.drop_during_down = True
        self.cleanup()
        self.assert_owned_removed()

    def test_permanent_outage_expires_and_keeps_failure(self):
        self.docker.permanent = True
        with self.assertRaises(RuntimeError):
            self.cleanup()
        self.assertGreaterEqual(self.clock.now, 3)
        self.assertTrue(self.docker.volumes)

    def test_config_error_is_not_retried_or_exposed_as_secret(self):
        self.docker.down_error = True
        with self.assertRaises(RuntimeError) as error:
            self.cleanup()
        self.assertEqual(self.clock.now, 0)
        self.assertNotIn("test-secret", str(error.exception))
        self.assertTrue(self.docker.volumes)

    def test_successful_down_with_remaining_volume_still_fails(self):
        self.docker.leave_volume = True
        with self.assertRaises(RuntimeError):
            self.cleanup()
        self.assertTrue(self.docker.volumes)

    def test_image_in_use_is_not_forced_or_silently_ignored(self):
        self.docker.image_error = True
        with self.assertRaises(RuntimeError):
            self.cleanup()
        self.assertTrue(self.docker.image)
        self.assertEqual(self.clock.now, 0)

    def test_non_test_project_is_rejected_before_mutation(self):
        self.project = "studyroom"
        with self.assertRaises(ValueError):
            self.cleanup()
        self.assertTrue(self.docker.containers)

    def test_project_argument_mismatch_is_rejected(self):
        self.command[3] = "studyroom"
        with self.assertRaises(ValueError):
            self.cleanup()
        self.assertTrue(self.docker.containers)

    def test_other_image_is_rejected_before_mutation(self):
        self.image = "postgres:17"
        with self.assertRaises(ValueError):
            self.cleanup()
        self.assertTrue(self.docker.image)

    def test_another_test_image_is_rejected_before_mutation(self):
        self.image = "studyroom-backend-check:abcdef012345"
        with self.assertRaises(ValueError):
            self.cleanup()
        self.assertTrue(self.docker.image)

    def test_failed_build_without_image_still_cleans_project(self):
        self.image = None
        self.cleanup()
        self.assertFalse(self.docker.containers)
        self.assertFalse(self.docker.volumes)
        self.assertTrue(self.docker.image)

    def test_permission_denied_does_not_wait_or_change_endpoint(self):
        self.docker.permission_denied = True
        with self.assertRaises(RuntimeError):
            self.cleanup()
        self.assertEqual(self.clock.now, 0)
        self.assertTrue(self.docker.containers)

    def test_command_timeout_is_a_failure(self):
        self.docker.command_timeout = True
        with self.assertRaises(RuntimeError):
            self.cleanup()
        self.assertTrue(self.docker.containers)

    def test_successful_cleanup_does_not_hide_original_test_failure(self):
        with self.assertRaisesRegex(AssertionError, "원래 화면 테스트 실패"):
            try:
                raise AssertionError("원래 화면 테스트 실패")
            finally:
                self.cleanup()
        self.assert_owned_removed()


if __name__ == "__main__":
    unittest.main()
