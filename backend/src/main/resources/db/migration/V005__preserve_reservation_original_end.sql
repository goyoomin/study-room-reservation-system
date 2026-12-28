-- NULL은 아직 연장되지 않은 예약이다. 기존 행/식별자/취소 이력을 변경하지 않는다.
-- 첫 연장은 end_at 갱신과 같은 트랜잭션에서 이전 end_at을 원본으로 기록한다.
ALTER TABLE reservations ADD COLUMN original_end_at TIMESTAMPTZ;
ALTER TABLE reservations ADD CONSTRAINT reservations_original_end_range_check
    CHECK (original_end_at IS NULL OR (start_at < original_end_at AND original_end_at <= end_at));
