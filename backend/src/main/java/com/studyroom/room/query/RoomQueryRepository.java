package com.studyroom.room.query;

import com.studyroom.room.Room;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface RoomQueryRepository extends Repository<Room, Long> {
    long countByStatus(Room.Status status);

    @Query(value = """
            select new com.studyroom.room.query.RoomRow(r.id, r.name, r.location, r.capacity,
                r.description, r.status, r.createdAt, r.updatedAt)
            from Room r where r.status = :status
            """, countQuery = "select count(r) from Room r where r.status = :status")
    Page<RoomRow> findVisible(@Param("status") Room.Status status, Pageable pageable);

    @Query("""
            select new com.studyroom.room.query.RoomRow(r.id, r.name, r.location, r.capacity,
                r.description, r.status, r.createdAt, r.updatedAt)
            from Room r where r.id = :id and r.status = :status
            """)
    Optional<RoomRow> findVisibleById(@Param("id") long id, @Param("status") Room.Status status);
}
