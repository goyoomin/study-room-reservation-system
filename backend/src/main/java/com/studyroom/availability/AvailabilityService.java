package com.studyroom.availability;

import com.studyroom.common.config.BookingPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AvailabilityService {
    private final AvailabilityQueryRepository queries;
    private final BookingPolicy policy;
    private final Clock clock;
    private final AvailabilityCalculator.Schedule schedule;
    private final AvailabilityCalculator calculator = new AvailabilityCalculator();

    AvailabilityService(AvailabilityQueryRepository queries, BookingPolicy policy, Clock clock) {
        this.queries = queries;
        this.policy = policy;
        this.clock = clock;
        this.schedule = new AvailabilityCalculator.Schedule(ZoneId.of(policy.timezone()),
                LocalTime.parse(policy.businessOpen()), LocalTime.parse(policy.businessClose()),
                policy.slotMinutes(), policy.bookingWindowDays());
    }

    @Transactional(readOnly = true)
    public Response get(long roomId, LocalDate date) {
        Instant now = clock.instant();
        long days = ChronoUnit.DAYS.between(now.atZone(schedule.timezone()).toLocalDate(), date);
        if (days < 0 || days >= schedule.bookingWindowDays()) throw new AvailabilityDateOutOfRange();
        var window = new TimeRange(date.atStartOfDay(schedule.timezone()).toInstant(),
                date.plusDays(1).atStartOfDay(schedule.timezone()).toInstant());
        var snapshot = queries.findActiveRoomOccupancy(roomId, window).orElseThrow(MissingRoom::new);
        var slots = calculator.calculate(date, now, schedule, snapshot.reservations(), snapshot.closures())
                .stream().map(range -> new Slot(range.startAt(), range.endAt())).toList();
        return new Response(Long.toString(roomId), date, policy, now, slots);
    }

    record Slot(Instant startAt, Instant endAt) {}
    record Response(String roomId, LocalDate date, BookingPolicy bookingPolicy, Instant serverNow, List<Slot> slots) {}
    static final class MissingRoom extends RuntimeException {}
}
