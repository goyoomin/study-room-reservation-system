# StudyRoom 프론트엔드

## 실행

Node.js 24와 npm이 필요합니다. 이 디렉터리에서 실행합니다.

```sh
npm ci
npm run dev
```

개발 서버 주소는 실행 결과에서 확인합니다. 일반 컴퓨터에서는 터미널에 표시된 로컬 주소로 접속합니다. JupyterHub에서는 터미널의 localhost가 원격 서버를 가리키므로 브라우저 주소의 JupyterHub 도메인 뒤에 `/jupyter/user/<사용자명>/proxy/absolute/5173/`를 붙여 접속합니다. 접두사는 학교 환경의 `JUPYTERHUB_SERVICE_PREFIX`에 따라 자동 설정됩니다. 이 기능은 Jupyter 서버 프록시가 활성화된 환경을 전제로 합니다.

첫 화면에서 활성 스터디룸 목록을 조회하고 각 룸의 상세 정보를 확인할 수 있습니다. 실제 데이터를 보려면 백엔드와 PostgreSQL을 실행하고 아래 API 프록시를 설정해야 합니다. 등록된 활성 룸이 없으면 빈 목록이 표시됩니다. 백엔드 실행 방법은 [백엔드 안내](../backend/README.md)를 참고하세요.

접속할 때 호스트가 허용되지 않는다는 오류가 나오면 `.env.local`에 `DEV_ALLOWED_HOST=학교-주피터랩-도메인`을 설정하고 서버를 다시 시작합니다. 도메인만 입력하고 `https://`, 경로, 포트는 넣지 않습니다. 이 설정은 Git에 포함되지 않습니다.

`npm run build` 후 `npm run preview`는 빌드 결과를 일반 로컬 환경에서 확인하기 위한 기능입니다. 현재 JupyterHub 프록시를 통한 preview는 지원하지 않습니다. 주피터랩에서 확인할 때는 위의 `npm run dev` 경로를 사용합니다.

## 검사

```sh
npm run typecheck
npm run lint
npm test
npm run build
```

긴 룸 정보가 화면 밖으로 넘치지 않는지 Chromium에서 확인하려면 브라우저를 설치하고 별도 테스트를 실행합니다.

```sh
npx playwright install chromium
npm run test:browser
```

이 검사는 가상 API 응답을 사용하여 320px, 375px, 1280px의 목록 및 상세 화면을 확인합니다. Linux에서는 Chromium 실행에 필요한 시스템 라이브러리와 글꼴이 추가로 필요할 수 있습니다. 현재 `frontend-check` CI는 이 브라우저 검사를 실행하지 않습니다.

## 개발 API 프록시

서버 주소를 두 사람이 정한 후, 이 디렉터리의 Git에 포함되지 않는 `.env.local`에 다음 형식으로 설정하고 개발 서버를 다시 시작합니다.

```dotenv
DEV_API_PROXY_TARGET=http://127.0.0.1:8090
```

주소는 예시입니다. 값이 설정된 경우에만 API 요청을 해당 서버로 전달합니다. JupyterHub에서는 앱 기본 경로 아래의 `api`를 사용합니다. 설정하지 않으면 프록시는 켜지지 않습니다. 서버와 연결되는지는 별도 통합 검증이 필요합니다.

`npm test`는 임시 서버를 사용해 주피터랩 경로, 허용 호스트, API 프록시와 기본 라우팅을 확인하고, 모의 API 응답으로 룸 목록과 상세 화면을 검사합니다. 실제 백엔드 연결이나 브라우저 수동 검증을 대체하지 않습니다.

## 회원·인증 화면 (A03)

`/signup`, `/login`, `/account`와 계정 메뉴를 제공합니다. 같은 출처의 API 프록시를 연결한 뒤 사용합니다.
서버 미연결/장애와 비로그인은 다른 상태로 안내하며 가입 후에는 직접 로그인합니다.
CSRF 토큰은 메모리에만 보관하고 로그인/로그아웃 후 다시 조회합니다. 회원·암호·세션을 브라우저 저장소에 저장하지 않습니다.

`npm test`는 기존4개 서버/프록시 검사와 Vitest API/화면 검사를 함께 수행합니다.
실제 DB·브라우저·별도 관리 JVM 검증은 루트의 `python3 backend/scripts/verify_auth_e2e.py`로 실행합니다.
준비·범위·관리 명령은 [A03 문서](../docs/a03-auth.md), 결과는 [검증 기록](../docs/test-results/a03-auth.md)을 확인합니다.

`integration-test`는 격리된 실제 PostgreSQL에서 인증 및 공개 룸 이동 5건과,
별도 모의 API의 룸 반응형 검사 6건을 순서대로 실행합니다. 회원·룸 화면은 하나의 라우터와 QueryClient를 사용하며,
로그인/로그아웃 때 계정 메뉴를 즉시 갱신하고 이전 계정의 다른 캐시를 제거합니다.
