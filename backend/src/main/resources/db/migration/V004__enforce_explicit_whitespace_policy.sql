-- Unicode 17.0 White_Space의 고정된 25자만 경계에서 제거한다.
-- 내부 공백·대소문자·비밀번호 등은 이 함수가 변경하지 않는다.
CREATE FUNCTION studyroom_trim_whitespace(value TEXT) RETURNS TEXT
LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
AS $function$
    SELECT pg_catalog.btrim(value,
        U&'\0009\000A\000B\000C\000D\0020\0085\00A0\1680\2000\2001\2002\2003\2004\2005\2006\2007\2008\2009\200A\2028\2029\202F\205F\3000');
$function$;

-- 검사와 제약 변경 사이의 쓰기를 막는다. 단일 인스턴스의 시작 시점에 적용한다.
LOCK TABLE members, rooms, closures IN SHARE ROW EXCLUSIVE MODE;

-- 기존 계정/룸을 자동 합치거나 삭제하지 않는다. 정규화할 행이 있으면 원본을 보존하고 중단한다.
-- PostgreSQL 트랜잭션 안에서 함수·제약·인덱스 변경 전체가 롤백된다.
DO $preflight$
BEGIN
    IF EXISTS (
        SELECT 1 FROM members
        WHERE email <> lower(studyroom_trim_whitespace(email))
           OR studyroom_trim_whitespace(email) = ''
           OR char_length(studyroom_trim_whitespace(name)) NOT BETWEEN 2 AND 50
    ) OR EXISTS (
        SELECT 1 FROM rooms
        WHERE name <> studyroom_trim_whitespace(name)
           OR char_length(studyroom_trim_whitespace(name)) NOT BETWEEN 1 AND 50
           OR char_length(studyroom_trim_whitespace(location)) NOT BETWEEN 1 AND 100
    ) OR EXISTS (
        SELECT 1 FROM closures
        WHERE char_length(studyroom_trim_whitespace(reason)) NOT BETWEEN 1 AND 200
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '23514',
            MESSAGE = 'Existing data violates the whitespace policy; inspect and explicitly correct affected rows before retrying migration.';
    END IF;
END;
$preflight$;

ALTER TABLE members
    DROP CONSTRAINT members_email_normalized,
    DROP CONSTRAINT members_name_check,
    ADD CONSTRAINT members_email_normalized CHECK (
        email = lower(studyroom_trim_whitespace(email)) AND char_length(email) > 0
    ),
    ADD CONSTRAINT members_name_check CHECK (char_length(studyroom_trim_whitespace(name)) BETWEEN 2 AND 50);

ALTER TABLE rooms
    DROP CONSTRAINT rooms_name_check,
    DROP CONSTRAINT rooms_name_trimmed_check,
    DROP CONSTRAINT rooms_location_check,
    ADD CONSTRAINT rooms_name_check CHECK (char_length(studyroom_trim_whitespace(name)) BETWEEN 1 AND 50),
    ADD CONSTRAINT rooms_name_trimmed_check CHECK (name = studyroom_trim_whitespace(name)),
    ADD CONSTRAINT rooms_location_check CHECK (char_length(studyroom_trim_whitespace(location)) BETWEEN 1 AND 100);

DROP INDEX rooms_normalized_name_unique;
CREATE UNIQUE INDEX rooms_normalized_name_unique ON rooms (lower(studyroom_trim_whitespace(name)));

ALTER TABLE closures
    DROP CONSTRAINT closures_reason_check,
    ADD CONSTRAINT closures_reason_check CHECK (char_length(studyroom_trim_whitespace(reason)) BETWEEN 1 AND 200);
