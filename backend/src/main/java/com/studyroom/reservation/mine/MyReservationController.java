package com.studyroom.reservation.mine;

import com.studyroom.auth.SessionMember;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MyReservationController {
    private final MyReservationQuery query;
    private final MyReservationCancel cancellation;
    MyReservationController(MyReservationQuery query, MyReservationCancel cancellation) { this.query = query; this.cancellation = cancellation; }

    @GetMapping("/api/v1/reservations/me")
    ResponseEntity<MyReservationQuery.Page> list(Authentication auth, @RequestParam(required=false) String page,
            @RequestParam(required=false) String size, @RequestParam(required=false) String status) {
        long member = member(auth);
        int p = page == null ? 0 : integer(page);
        int n = size == null ? 20 : integer(size);
        if (n < 1 || n > 100 || (status != null && !status.equals("ACTIVE") && !status.equals("CANCELLED"))) throw new InvalidMyReservationQuery();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(query.list(member, p, n, status));
    }

    @GetMapping("/api/v1/reservations/{reservationId}")
    ResponseEntity<MyReservationQuery.Reservation> detail(Authentication auth, @PathVariable String reservationId) {
        long member = member(auth);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(query.detail(member, id(reservationId)));
    }
    @DeleteMapping("/api/v1/reservations/{reservationId}")
    ResponseEntity<Void> cancel(Authentication auth, @PathVariable String reservationId) {
        cancellation.cancel(member(auth),id(reservationId));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    private static long id(String raw) {
        if (!raw.matches("[1-9][0-9]*")) throw new InvalidMyReservationQuery();
        try { return Long.parseLong(raw); } catch (NumberFormatException exception) { throw new InvalidMyReservationQuery(); }
    }
    private static long member(Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof SessionMember member)) throw new MissingMyReservationAuth();
        return member.memberId();
    }
    private static int integer(String raw) {
        if (!raw.matches("[0-9]+")) throw new InvalidMyReservationQuery();
        try { return Integer.parseInt(raw); } catch (NumberFormatException exception) { throw new InvalidMyReservationQuery(); }
    }
}
final class InvalidMyReservationQuery extends RuntimeException {}
final class MissingMyReservationAuth extends RuntimeException {}
