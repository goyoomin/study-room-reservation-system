package com.studyroom.reservation.extend;

import com.studyroom.common.config.BookingPolicy;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods=false)
class ReservationExtensionConfiguration {
    @Bean ReservationExtensionTimeValidator.Rules extensionTimeRules(BookingPolicy booking,
            @Value("${studyroom.booking.max-extension-minutes:60}") int extensionMinutes,
            @Value("${studyroom.booking.extension-notice-minutes:30}") int noticeMinutes) {
        return new ReservationExtensionTimeValidator.Rules(ZoneId.of(booking.timezone()),
                LocalTime.parse(booking.businessOpen()),LocalTime.parse(booking.businessClose()),booking.slotMinutes(),
                extensionMinutes,Math.addExact(booking.maxReservationMinutes(),extensionMinutes),noticeMinutes);
    }
}
