"""DB 중단 HTTP 검사의 제한된 상태/코드만 CI 로그에 보고한다."""
import argparse
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
CODES = {"SERVICE_TEMPORARILY_UNAVAILABLE", "AUTHENTICATION_REQUIRED",
         "ACCESS_DENIED", "INTERNAL_SERVER_ERROR", "UNAVAILABLE"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", type=Path, default=ROOT / "backend/build/test-results/outage-http.jsonl")
    path = parser.parse_args().report
    try:
        with path.open("rb") as stream:
            raw = stream.read(4097)
        if len(raw) > 4096:
            raise ValueError()
        records = [json.loads(line) for line in raw.decode("utf-8").splitlines() if line.strip()]
        if len(records) != 2:
            raise ValueError()
        for record, phase in zip(records, ["stopped", "evicted"]):
            if (not isinstance(record, dict) or set(record) != {"phase", "status", "code"}
                    or record["phase"] != phase or type(record["status"]) is not int
                    or not 100 <= record["status"] <= 599
                    or not isinstance(record["code"], str) or record["code"] not in CODES):
                raise ValueError()
    except FileNotFoundError:
        print("NOT RUN: DB 중단 HTTP 진단 파일이 없습니다.", file=sys.stderr)
        return 1
    except (OSError, ValueError, UnicodeError, TypeError):
        print("FAIL: DB 중단 HTTP 진단 형식 또는 완전성을 확인할 수 없습니다.", file=sys.stderr)
        return 1
    for record in records:
        print(f"DB_OUTAGE phase={record['phase']} status={record['status']} code={record['code']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
