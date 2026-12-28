package com.studyroom.reservation.extend;

import static org.assertj.core.api.Assertions.*;
import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class ExtensionMigrationTest {
    @Container static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @Test void upgradesV004WithoutChangingExistingRowsIdentifiersOrCancellationHistory()throws Exception {
        String url=database();Flyway.configure().dataSource(url,DB.getUsername(),DB.getPassword()).target("004").load().migrate();
        try(var c=connect(url);var s=c.createStatement()) {
            seed(s);
            s.executeUpdate("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by,updated_at) VALUES (1,1,'2027-01-05T03:00Z','2027-01-05T04:00Z',1,'CANCELLED','2027-01-04T03:00Z',1,'2027-01-04T04:00Z')");
            String before=text(s,"SELECT jsonb_agg(to_jsonb(r) ORDER BY r.id)::text FROM reservations r");
            assertThat(Flyway.configure().dataSource(url,DB.getUsername(),DB.getPassword()).load().migrate().migrationsExecuted).isEqualTo(1);
            assertThat(text(s,"SELECT jsonb_agg((to_jsonb(r)-'original_end_at') ORDER BY r.id)::text FROM reservations r")).isEqualTo(before);
            assertThat(text(s,"SELECT bool_and(original_end_at IS NULL) FROM reservations")).isEqualTo("t");
            assertThat(text(s,"SELECT count(*) FROM flyway_schema_history WHERE version='005' AND success")).isEqualTo("1");
            assertThat(Flyway.configure().dataSource(url,DB.getUsername(),DB.getPassword()).load().migrate().migrationsExecuted).isZero();
        }
    }
    @Test void supportsOldInsertAndCancelWhileRejectingInvalidOriginalRange()throws Exception {
        String url=database();Flyway.configure().dataSource(url,DB.getUsername(),DB.getPassword()).load().migrate();
        try(var c=connect(url);var s=c.createStatement()) {
            assertThat(text(s,"SELECT count(*) FROM information_schema.columns WHERE table_name='reservations' AND column_name='original_end_at' AND is_nullable='YES'")).isEqualTo("1");seed(s);
            assertThatThrownBy(()->s.executeUpdate("UPDATE reservations SET original_end_at=start_at WHERE id=1")).isInstanceOf(SQLException.class).satisfies(e->assertThat(((SQLException)e).getSQLState()).isEqualTo("23514"));
            assertThatThrownBy(()->s.executeUpdate("UPDATE reservations SET original_end_at=end_at+interval '1 minute' WHERE id=1")).isInstanceOf(SQLException.class).satisfies(e->assertThat(((SQLException)e).getSQLState()).isEqualTo("23514"));
            s.executeUpdate("UPDATE reservations SET original_end_at=end_at,end_at=end_at+interval '30 minutes' WHERE id=1");
            s.executeUpdate("UPDATE reservations SET status='CANCELLED',cancelled_by=member_id,cancelled_at=current_timestamp WHERE id=1");
            assertThat(text(s,"SELECT original_end_at < end_at AND status='CANCELLED' FROM reservations WHERE id=1")).isEqualTo("t");
        }
    }
    static void seed(Statement s)throws SQLException {
        s.executeUpdate("INSERT INTO members(email,password_hash,name,role) VALUES ('migration@example.test','fake-hash','이전회원','USER')");
        s.executeUpdate("INSERT INTO rooms(name,location,capacity,status) VALUES ('이전룸','가상시설',4,'ACTIVE')");
        s.executeUpdate("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (1,1,'2027-01-05T01:00Z','2027-01-05T02:00Z',2,'ACTIVE')");
    }
    static String database()throws SQLException {String n="ext_"+UUID.randomUUID().toString().replace("-","");try(var c=connect(DB.getJdbcUrl());var s=c.createStatement()){s.execute("CREATE DATABASE "+n);}return DB.getJdbcUrl().replace("/"+DB.getDatabaseName(),"/"+n);}
    static Connection connect(String url)throws SQLException{return DriverManager.getConnection(url,DB.getUsername(),DB.getPassword());}
    static String text(Statement s,String q)throws SQLException{try(var r=s.executeQuery(q)){r.next();return r.getString(1);}}
}
