# StudyRoom 시안 자산 출처

## 공간 예시 이미지

`rooms/oak.png`, `fern.png`, `cedar.png`, `archive.png`는 팀에서 제공한
`stitch_studyroom_booking_platform_ui (1).zip`의 `1._desktop/images/image_1.png`부터
`image_4.png`를 순서대로 복사했다. 원본 이미지의 바이트는 변경하지 않았다.
원본 ZIP의 SHA-256은 `bbb92bbf7006e28c4b9d147fc9c87cd4e236b8a66386ebbfd22a62cb6da4aca7`이다.

현재는 룸 ID에 따라 같은 예시 이미지가 목록과 상세에 표시된다. 실제 시설 사진 또는
관리자가 업로드한 사진이라는 의미는 아니다. 실제 사진 관리 API 도입 시 교체한다.
원본 ZIP과 32개 HTML 전체를 서비스 번들에 포함하지 않는다.

## 글꼴

- Pretendard Variable v1.3.9, SIL Open Font License 1.1
- [공식 저장소의 고정 버전](https://github.com/orioncactus/pretendard/tree/v1.3.9)
- [배포 파일](https://cdn.jsdelivr.net/gh/orioncactus/pretendard@v1.3.9/packages/pretendard/dist/web/variable/woff2/PretendardVariable.woff2)
- `fonts/PretendardVariable.woff2` SHA-256: `9599f12fd42fc0bce1cd50b47a0c022e108d7aa64dd0d1bb0ed44f3282d900b4`
- 원문 라이선스: `fonts/LICENSE.txt`

폰트와 이미지 모두 저장소의 정적 자산으로 제공한다. 화면 실행 중 외부 CDN이나
Google Fonts를 요청하지 않는다. 필요한 선형 아이콘은 공유 SVG 컴포넌트로 표시한다.
