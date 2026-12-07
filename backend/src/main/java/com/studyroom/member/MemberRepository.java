package com.studyroom.member;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {
    Optional<Member> findByEmail(String email);
    long countByRole(Member.Role role);
    @Query(value = "select lower(studyroom_trim_whitespace(:email))", nativeQuery = true)
    String normalizeEmail(@Param("email") String email);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id=:id")
    Optional<Member> lockById(@Param("id") long id);
}
