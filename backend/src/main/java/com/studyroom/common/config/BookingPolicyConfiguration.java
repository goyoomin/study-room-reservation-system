package com.studyroom.common.config;

import java.time.LocalTime;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class BookingPolicyConfiguration {
    @Bean
    Clock applicationClock() { return Clock.systemUTC(); }

    @Bean
    BookingPolicy bookingPolicy(
            @Value("${studyroom.booking.timezone:Asia/Seoul}") String timezone,
            @Value("${studyroom.booking.business-open:09:00}") String businessOpen,
            @Value("${studyroom.booking.business-close:22:00}") String businessClose,
            @Value("${studyroom.booking.slot-minutes:30}") int slotMinutes,
            @Value("${studyroom.booking.min-reservation-minutes:30}") int minMinutes,
            @Value("${studyroom.booking.max-reservation-minutes:180}") int maxMinutes,
            @Value("${studyroom.booking.booking-window-days:14}") int windowDays) {
        var zone = ZoneId.of(timezone);
        var open = LocalTime.parse(businessOpen);
        var close = LocalTime.parse(businessClose);
        if (!"Asia/Seoul".equals(zone.getId()) || !open.isBefore(close) || slotMinutes < 1
                || minMinutes < 1 || maxMinutes < minMinutes || windowDays < 1
                || open.getSecond() != 0 || open.getNano() != 0 || close.getSecond() != 0 || close.getNano() != 0
                || (open.getHour() * 60 + open.getMinute()) % slotMinutes != 0
                || (close.getHour() * 60 + close.getMinute()) % slotMinutes != 0
                || minMinutes % slotMinutes != 0 || maxMinutes % slotMinutes != 0
                || java.time.Duration.between(open, close).toMinutes() < maxMinutes) {
            throw new IllegalArgumentException("Invalid booking policy configuration");
        }
        var format = DateTimeFormatter.ofPattern("HH:mm");
        return new BookingPolicy(zone.getId(), open.format(format), close.format(format),
                slotMinutes, minMinutes, maxMinutes, windowDays);
    }
}
