package com.studyroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class WhitespaceUpgradeTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");

    @Test
    void upgradesCanonicalRowsWithoutChangingIdentityOrReservationReferences() throws Exception {
        try (var old = legacyDatabase()) {
            seed(old);
            old.execute("UPDATE rooms SET description=? WHERE id=1", "\t설명 내부와 경계 공백\n");
            assertThat(old.migrate()).isEqualTo(1);
            assertThat(old.number("SELECT member_id FROM reservations WHERE id=1")).isEqualTo(1);
            assertThat(old.number("SELECT room_id FROM reservations WHERE id=1")).isEqualTo(1);
            assertThat(old.text("SELECT name FROM rooms WHERE id=1")).isEqualTo("Room");
            assertThat(old.text("SELECT description FROM rooms WHERE id=1")).isEqualTo("\t설명 내부와 경계 공백\n");
            assertThat(old.text("SELECT password_hash FROM members WHERE id=1")).isEqualTo("fake-hash");
            assertThat(old.migrate()).isZero();
        }
    }

    @Test
    void refusesRoomCollisionWithoutMergingRoomsOrReservations() throws Exception {
        try (var old = legacyDatabase()) {
            seed(old);
            old.execute("INSERT INTO rooms(name,location,capacity,status) VALUES (?,'2층',8,'ACTIVE')", "\tRoom\t");
            old.execute("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) "
                    + "VALUES (1,2,'2030-01-02T12:00Z','2030-01-02T13:00Z',2,'ACTIVE')");
            refused(old);
            assertThat(old.number("SELECT count(*) FROM rooms")).isEqualTo(2);
            assertThat(old.number("SELECT count(*) FROM reservations")).isEqualTo(2);
            assertThat(old.number("SELECT room_id FROM reservations WHERE id=2")).isEqualTo(2);
            assertThat(old.text("SELECT name FROM rooms WHERE id=2")).isEqualTo("\tRoom\t");
        }
    }

    @Test
    void refusesEmailCollisionWithoutMergingAccounts() throws Exception {
        try (var old = legacyDatabase()) {
            seed(old);
            old.execute("INSERT INTO members(email,password_hash,name,role) VALUES (?,'second-hash','두번째회원','USER')",
                    "\tperson@example.test\t");
            refused(old);
            assertThat(old.number("SELECT count(*) FROM members")).isEqualTo(2);
            assertThat(old.text("SELECT password_hash FROM members WHERE id=2")).isEqualTo("second-hash");
            assertThat(old.text("SELECT email FROM members WHERE id=2")).isEqualTo("\tperson@example.test\t");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"member-name", "member-email", "room-name", "room-location", "closure-reason"})
    void refusesWhitespaceOnlyLegacyDataWithoutChangingIt(String field) throws Exception {
        try (var old = legacyDatabase()) {
            seed(old);
            String column = switch (field) {
                case "member-name" -> "members.name";
                case "member-email" -> "members.email";
                case "room-name" -> "rooms.name";
                case "room-location" -> "rooms.location";
                case "closure-reason" -> "closures.reason";
                default -> throw new IllegalArgumentException(field);
            };
            String[] target = column.split("\\.");
            old.execute("UPDATE " + target[0] + " SET " + target[1] + "=? WHERE id=1", "\t\t");
            refused(old);
            assertThat(old.text("SELECT " + target[1] + " FROM " + target[0] + " WHERE id=1")).isEqualTo("\t\t");
        }
    }

    @Test
    void allowsRetryAfterExplicitCorrectionWithoutDeletingMember() throws Exception {
        try (var old = legacyDatabase()) {
            seed(old);
            old.execute("UPDATE members SET email=? WHERE id=1", "\tperson@example.test\t");
            refused(old);
            old.execute("UPDATE members SET email='person@example.test' WHERE id=1");
            assertThat(old.migrate()).isEqualTo(1);
            assertThat(old.number("SELECT member_id FROM reservations WHERE id=1")).isEqualTo(1);
            assertThat(old.migrate()).isZero();
        }
    }

    private void refused(LegacyDatabase old) throws Exception {
        FlywayException error = catchThrowableOfType(FlywayException.class, old::migrate);
        assertThat(error).isNotNull();
        SQLException sql = null;
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException found) { sql = found; break; }
        }
        assertThat((Throwable) sql).isNotNull();
        assertThat(sql.getSQLState()).isEqualTo("23514");
        assertThat(error.getMessage()).doesNotContain("person@example.test", "second-hash");
        assertThat(old.number("SELECT count(*) FROM flyway_schema_history WHERE version='004'")).isZero();
        assertThat(old.number("SELECT count(*) FROM rooms")).isGreaterThanOrEqualTo(1);
    }

    private void seed(LegacyDatabase old) throws Exception {
        old.execute("INSERT INTO members(email,password_hash,name,role) VALUES ('person@example.test','fake-hash','가상회원','USER')");
        old.execute("INSERT INTO rooms(name,location,capacity,status) VALUES ('Room','1층',4,'ACTIVE')");
        old.execute("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) "
                + "VALUES (1,1,'2030-01-02T10:00Z','2030-01-02T11:00Z',2,'ACTIVE')");
        old.execute("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) "
                + "VALUES (1,1,'2030-01-02T14:00Z','2030-01-02T15:00Z','점검','ACTIVE')");
    }

    private LegacyDatabase legacyDatabase() throws Exception {
        // 분리된 Testcontainers 안의 새 DB만 사용한다. 운영/개발 DB에는 연결하지 않는다.
        String name = "whitespace_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + name);
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("003").load().migrate();
        return new LegacyDatabase(url, DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    private record LegacyDatabase(String url, Connection connection) implements AutoCloseable {
        int migrate() {
            return Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).load().migrate().migrationsExecuted;
        }
        void execute(String sql, Object... values) throws Exception {
            try (var statement = connection.prepareStatement(sql)) {
                for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
                statement.execute();
            }
        }
        long number(String sql) throws Exception {
            try (var statement = connection.createStatement(); var result = statement.executeQuery(sql)) {
                result.next(); return result.getLong(1);
            }
        }
        String text(String sql) throws Exception {
            try (var statement = connection.createStatement(); var result = statement.executeQuery(sql)) {
                result.next(); return result.getString(1);
            }
        }
        @Override public void close() throws SQLException { connection.close(); }
    }
}
