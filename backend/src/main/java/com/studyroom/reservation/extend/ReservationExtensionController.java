package com.studyroom.reservation.extend;

import com.studyroom.auth.SessionMember;
import com.studyroom.reservation.ReservationResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
public class ReservationExtensionController {
    private final ReservationExtensionService service;
    ReservationExtensionController(ReservationExtensionService service) { this.service=service; }
    @PatchMapping("/api/v1/reservations/{reservationId}/extension")
    ResponseEntity<ReservationResponse> extend(@AuthenticationPrincipal SessionMember member,
            @PathVariable String reservationId,@RequestBody JsonNode body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.extend(member.memberId(),
                ReservationExtensionInput.id(reservationId),ReservationExtensionInput.parse(body).endAt()));
    }
}
