package com.studyroom;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers
@Transactional
class JpaMappingTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @PersistenceContext EntityManager entities;

    @Test
    void validatesAllFiveEntityMappingsAgainstMigratedSchema() {
        Set<String> names = entities.getMetamodel().getEntities().stream()
                .map(type -> type.getName()).collect(Collectors.toSet());
        assertThat(names).containsExactlyInAnyOrder("Member", "Room", "Reservation", "Closure", "AuditLog");
    }

    @Test
    void readsIdentityForeignKeysTimestampsStatusesAndJsonThroughJpa() {
        long member = id("INSERT INTO members(email,password_hash,name,role) VALUES ('mapped@example.test','fake-hash','가상회원','ADMIN') RETURNING id");
        long room = id("INSERT INTO rooms(name,location,capacity,status) VALUES ('매핑룸','1층',4,'ACTIVE') RETURNING id");
        long reservation = id("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES ("
                + member + "," + room + ",'2030-01-02T10:00:00+09:00','2030-01-02T11:00:00+09:00',2,'ACTIVE') RETURNING id");
        long closure = id("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES ("
                + room + "," + member + ",'2030-01-02T12:00:00+09:00','2030-01-02T13:00:00+09:00','점검','ACTIVE') RETURNING id");
        long audit = id("INSERT INTO audit_logs(actor_id,actor_type,action,resource_type,resource_id,changes) VALUES ("
                + member + ",'MEMBER','ROOM_CREATED','ROOM'," + room + ",'{\"capacity\":4}') RETURNING id");

        Object[] memberRow = row("select m.id,m.email,m.securityVersion,m.role from Member m where m.id=:id", member);
        assertThat(memberRow[0]).isEqualTo(member);
        assertThat(memberRow[1]).isEqualTo("mapped@example.test");
        assertThat(memberRow[2]).isEqualTo(0L);
        assertThat(memberRow[3].toString()).isEqualTo("ADMIN");
        assertThat(row("select r.name,r.capacity,r.status from Room r where r.id=:id", room))
                .extracting(Object::toString).containsExactly("매핑룸", "4", "ACTIVE");
        Object[] booking = row("select r.memberId,r.roomId,r.startAt,r.status from Reservation r where r.id=:id", reservation);
        assertThat(booking[0]).isEqualTo(member);
        assertThat(booking[1]).isEqualTo(room);
        assertThat(booking[2]).isEqualTo(Instant.parse("2030-01-02T01:00:00Z"));
        assertThat(booking[3].toString()).isEqualTo("ACTIVE");
        assertThat(row("select c.createdBy,c.reason,c.status from Closure c where c.id=:id", closure))
                .extracting(Object::toString).containsExactly(Long.toString(member), "점검", "ACTIVE");
        Object[] auditRow = row("select a.actorId,a.actorType,a.changes from AuditLog a where a.id=:id", audit);
        assertThat(auditRow[0]).isEqualTo(member);
        assertThat(auditRow[1].toString()).isEqualTo("MEMBER");
        assertThat(auditRow[2]).isEqualTo(java.util.Map.of("capacity", 4));
    }

    private long id(String sql) { return ((Number) entities.createNativeQuery(sql).getSingleResult()).longValue(); }
    private Object[] row(String jpql, long id) {
        return entities.createQuery(jpql, Object[].class).setParameter("id", id).getSingleResult();
    }
}
