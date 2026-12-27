package com.studyroom.admin.reservations;

import com.studyroom.common.config.BookingPolicy;
import java.time.*;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/reservations")
class AdminReservationController {
    private final AdminReservationService service;
    private final Clock clock;
    private final ZoneId zone;
    AdminReservationController(AdminReservationService service,Clock clock,BookingPolicy policy) {
        this.service=service;this.clock=clock;this.zone=ZoneId.of(policy.timezone());
    }
    @GetMapping ResponseEntity<AdminReservationService.ReservationPage> list(@RequestParam MultiValueMap<String,String> input) {
        return ResponseEntity.ok().header("Cache-Control","no-store")
            .body(service.list(AdminReservationQuery.parse(input,clock,zone)));
    }
}
