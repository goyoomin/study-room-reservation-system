"""복원 리허설의 새 백업 파일을 비공개로 기록하고 부분 결과를 제거한다."""
import os
from pathlib import Path
import subprocess


def write_archive(path: Path, command: list[str], env: dict) -> None:
    created = False
    try:
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        created = True
        with os.fdopen(fd, "wb") as output:
            result = subprocess.run(command, env=env, stdout=output, stderr=subprocess.PIPE, timeout=120)
            if result.returncode:
                raise RuntimeError("백업 명령이 실패했습니다.")
        with path.open("rb") as archive:
            if archive.read(5) != b"PGDMP":
                raise RuntimeError("유효한 custom 백업이 아닙니다.")
    except BaseException as error:
        if created:
            path.unlink(missing_ok=True)
        if isinstance(error, (OSError, subprocess.SubprocessError)):
            raise RuntimeError("백업 파일 기록에 실패했습니다.") from None
        raise
