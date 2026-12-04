-- V001 사용 중 저장될 수 있었던 앞뒤 공백만 제거하며 ID와 예약 참조를 보존한다.
-- V001의 정규화 고유 인덱스 때문에 trim으로 새 중복이 생기지는 않는다.
UPDATE rooms
SET name = btrim(name), updated_at = CURRENT_TIMESTAMP
WHERE name <> btrim(name);
