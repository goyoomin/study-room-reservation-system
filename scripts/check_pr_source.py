"""공동 합의된 동일 저장소 PR 경로만 허용한다."""
import json
import re
import sys
from pathlib import Path

REPOSITORY = 'goyoomin/study-room-reservation-system'


def allowed_pr(event):
    try:
        pr = event['pull_request']
        head = pr['head']['ref']
        base = pr['base']['ref']
        if pr['head']['repo']['full_name'] != REPOSITORY or pr['base']['repo']['full_name'] != REPOSITORY:
            return False
        if base == 'main':
            return head == 'dev'
        if base == 'dev':
            return head == 'main' or re.fullmatch(r'(wonjin|yumin)/feature-[a-z0-9][a-z0-9-]*', head) is not None
        return False
    except (KeyError, TypeError):
        return False


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('사용법: python scripts/check_pr_source.py <PR 이벤트 JSON 경로>')
    data = json.loads(Path(sys.argv[1]).read_text())
    if not allowed_pr(data):
        raise SystemExit('FAIL: 허용되지 않은 PR 출발·대상 브랜치 또는 저장소입니다.')
    print('PASS: 합의된 PR 경로입니다.')
