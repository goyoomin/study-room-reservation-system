"""검사가 소유한 Compose 자원만 정리하고 일시적인 Docker 연결 장애를 기다린다."""
import math
import re
import subprocess
from time import monotonic, sleep


class _Disconnected(Exception):
    pass


def cleanup_compose_test(compose, project, image, *, env, timeout_seconds=60):
    """완료·잔여 없음만 성공으로 반환한다. 테스트 자체를 재실행하지 않는다."""
    match = re.fullmatch(r"studyroom-(app|browser)-check-([0-9a-f]{12})", project)
    if (match is None or len(compose) != 8
            or compose[:4] != ["docker", "compose", "-p", project]
            or compose[4] != "-f" or compose[6] != "--env-file"):
        raise ValueError("이 검사가 소유한 UUID Compose 프로젝트만 정리할 수 있습니다.")
    prefix = "studyroom-backend-check:" if match[1] == "app" else "studyroom-browser-check:"
    if image is not None and image != prefix + match[2]:
        raise ValueError("검사 프로젝트와 같은 UUID의 이미지 태그만 정리할 수 있습니다.")
    if not math.isfinite(timeout_seconds) or timeout_seconds <= 0:
        raise ValueError("정리 제한 시간은 유한한 양수여야 합니다.")
    deadline = monotonic() + timeout_seconds
    retries = 0

    def execute(args):
        remaining = deadline - monotonic()
        if remaining <= 0:
            raise RuntimeError(f"{project} Docker 자원 정리 제한 시간을 초과했습니다.")
        try:
            result = subprocess.run(args, env=env, text=True, capture_output=True,
                                    timeout=remaining)
        except subprocess.TimeoutExpired:
            raise RuntimeError(f"{project} Docker 정리 명령의 응답 시간이 초과됐습니다.") from None
        if result.returncode:
            detail = (result.stderr + result.stdout).lower()
            transport_errors = ("cannot connect to the docker daemon",
                                "failed to connect to the docker api",
                                "connection refused", "connection reset by peer",
                                "error during connect", "unexpected eof")
            if "permission denied" not in detail and any(x in detail for x in transport_errors):
                raise _Disconnected()
            # 원시 출력에는 환경값이 포함될 수 있으므로 그대로 예외에 넣지 않는다.
            raise RuntimeError(f"{project} Docker 정리 실패({args[1]}, exit {result.returncode}).")
        return result.stdout.strip()

    while True:
        try:
            execute(compose + ["--profile", "app", "down", "--volumes", "--remove-orphans"])
            if image is not None:
                reference = "reference=" + image
                if execute(["docker", "image", "ls", "-q", "--filter", reference]):
                    execute(["docker", "image", "rm", image])
                if execute(["docker", "image", "ls", "-q", "--filter", reference]):
                    raise RuntimeError(f"{project} 검사 이미지가 정리 후에도 남아 있습니다.")
            label = "label=com.docker.compose.project=" + project
            containers = execute(["docker", "ps", "-aq", "--filter", label])
            volumes = execute(["docker", "volume", "ls", "-q", "--filter", label])
            if containers or volumes:
                raise RuntimeError(f"{project} 검사 컨테이너 또는 볼륨이 정리 후에도 남아 있습니다.")
            return retries
        except _Disconnected:
            remaining = deadline - monotonic()
            if remaining <= 0:
                raise RuntimeError(f"{project} Docker 연결이 복구되지 않아 정리를 완료하지 못했습니다.") from None
            if retries == 0:
                print("Docker 연결 중단: 제한 시간 안에서 검사 UUID 자원 정리만 다시 시도합니다.", flush=True)
            retries += 1
            sleep(min(1, remaining))
