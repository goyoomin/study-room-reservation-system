const artwork = ['oak', 'fern', 'cedar', 'archive'] as const

// 사진 API 도입 전에는 사용자 제공 시안의 공간 예시 이미지를 사용한다.
export function roomArtwork(id: string) {
  const index = [...id].reduce((value, digit) => (value * 10 + Number(digit)) % artwork.length, 0)
  return import.meta.env.BASE_URL + 'design/rooms/' + artwork[(index + artwork.length - 1) % artwork.length] + '.png'
}
