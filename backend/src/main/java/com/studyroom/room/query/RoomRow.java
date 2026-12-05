package com.studyroom.room.query;

import com.studyroom.room.Room;
import java.time.Instant;

public record RoomRow(Long id, String name, String location, int capacity, String description,
                      Room.Status status, Instant createdAt, Instant updatedAt) {}
