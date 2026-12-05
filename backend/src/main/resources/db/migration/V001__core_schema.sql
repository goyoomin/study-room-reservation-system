CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE members (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(50) NOT NULL,
    role VARCHAR(20) NOT NULL,
    security_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT members_email_key UNIQUE (email),
    CONSTRAINT members_email_normalized CHECK (email = lower(btrim(email)) AND char_length(email) > 0),
    CONSTRAINT members_name_check CHECK (char_length(btrim(name)) BETWEEN 2 AND 50),
    CONSTRAINT members_role_check CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT members_security_version_check CHECK (security_version >= 0)
);

CREATE TABLE rooms (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    location VARCHAR(100) NOT NULL,
    capacity INTEGER NOT NULL,
    description VARCHAR(1000),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rooms_name_check CHECK (char_length(btrim(name)) BETWEEN 1 AND 50),
    CONSTRAINT rooms_location_check CHECK (char_length(btrim(location)) BETWEEN 1 AND 100),
    CONSTRAINT rooms_capacity_check CHECK (capacity BETWEEN 1 AND 100),
    CONSTRAINT rooms_status_check CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE UNIQUE INDEX rooms_normalized_name_unique ON rooms (lower(btrim(name)));

CREATE TABLE reservations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    member_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    attendee_count INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cancelled_at TIMESTAMPTZ,
    cancelled_by BIGINT,
    CONSTRAINT reservations_member_id_fkey FOREIGN KEY (member_id) REFERENCES members(id) ON DELETE RESTRICT,
    CONSTRAINT reservations_room_id_fkey FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE RESTRICT,
    CONSTRAINT reservations_cancelled_by_fkey FOREIGN KEY (cancelled_by) REFERENCES members(id) ON DELETE RESTRICT,
    CONSTRAINT reservations_time_check CHECK (start_at < end_at),
    CONSTRAINT reservations_attendee_count_check CHECK (attendee_count BETWEEN 1 AND 100),
    CONSTRAINT reservations_status_check CHECK (status IN ('ACTIVE', 'CANCELLED')),
    CONSTRAINT reservations_cancellation_check CHECK (
        (status = 'ACTIVE' AND cancelled_at IS NULL AND cancelled_by IS NULL)
        OR (status = 'CANCELLED' AND cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL AND cancelled_by = member_id)
    ),
    CONSTRAINT reservations_room_active_no_overlap EXCLUDE USING gist
        (room_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'ACTIVE'),
    CONSTRAINT reservations_member_active_no_overlap EXCLUDE USING gist
        (member_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'ACTIVE')
);

CREATE TABLE closures (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    room_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    released_by BIGINT,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    released_at TIMESTAMPTZ,
    CONSTRAINT closures_room_id_fkey FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE RESTRICT,
    CONSTRAINT closures_created_by_fkey FOREIGN KEY (created_by) REFERENCES members(id) ON DELETE RESTRICT,
    CONSTRAINT closures_released_by_fkey FOREIGN KEY (released_by) REFERENCES members(id) ON DELETE RESTRICT,
    CONSTRAINT closures_time_check CHECK (start_at < end_at),
    CONSTRAINT closures_reason_check CHECK (char_length(btrim(reason)) BETWEEN 1 AND 200),
    CONSTRAINT closures_status_check CHECK (status IN ('ACTIVE', 'RELEASED')),
    CONSTRAINT closures_release_check CHECK (
        (status = 'ACTIVE' AND released_at IS NULL AND released_by IS NULL)
        OR (status = 'RELEASED' AND released_at IS NOT NULL AND released_by IS NOT NULL)
    ),
    CONSTRAINT closures_room_active_no_overlap EXCLUDE USING gist
        (room_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'ACTIVE')
);

CREATE TABLE audit_logs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id BIGINT,
    actor_type VARCHAR(20) NOT NULL,
    action VARCHAR(50) NOT NULL,
    resource_type VARCHAR(30) NOT NULL,
    resource_id BIGINT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    changes JSONB NOT NULL,
    CONSTRAINT audit_logs_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES members(id) ON DELETE RESTRICT,
    CONSTRAINT audit_logs_actor_check CHECK (
        (actor_type = 'MEMBER' AND actor_id IS NOT NULL)
        OR (actor_type = 'SYSTEM' AND actor_id IS NULL)
    ),
    CONSTRAINT audit_logs_resource_id_check CHECK (resource_id > 0)
);

-- 중복 방지 GiST 인덱스와 별개인 FK 참조 검사의 기본 인덱스다.
-- 검색 최적화 인덱스는 A05/A09의 실제 쿼리와 실행 계획을 확인한 뒤 추가한다.
CREATE INDEX reservations_member_id_index ON reservations (member_id);
CREATE INDEX reservations_room_id_index ON reservations (room_id);
CREATE INDEX reservations_cancelled_by_index ON reservations (cancelled_by) WHERE cancelled_by IS NOT NULL;
CREATE INDEX closures_room_id_index ON closures (room_id);
CREATE INDEX closures_created_by_index ON closures (created_by);
CREATE INDEX closures_released_by_index ON closures (released_by) WHERE released_by IS NOT NULL;
CREATE INDEX audit_logs_actor_id_index ON audit_logs (actor_id) WHERE actor_id IS NOT NULL;
