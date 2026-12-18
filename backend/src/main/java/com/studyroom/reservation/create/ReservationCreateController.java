package com.studyroom.reservation.create;

import com.studyroom.auth.SessionMember;
import com.studyroom.reservation.ReservationResponse;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/reservations")
class ReservationCreateController {
    private final ReservationCreateService service;
    ReservationCreateController(ReservationCreateService service) { this.service = service; }
    @PostMapping
    ResponseEntity<ReservationResponse> create(@AuthenticationPrincipal SessionMember member, @RequestBody JsonNode body) {
        var reservation = service.create(member.memberId(), ReservationInput.parse(body));
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(reservation);
    }
}
