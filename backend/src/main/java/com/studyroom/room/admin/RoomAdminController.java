package com.studyroom.room.admin;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ADMIN 세션의 식별자를 감사 작업자로 사용한다. */
@RestController
@RequestMapping("/api/v1/admin/rooms")
class RoomAdminController {
    private final RoomAdminService service;
    RoomAdminController(RoomAdminService service) { this.service = service; }

    @GetMapping
    Page list(Authentication authentication, @RequestParam(required = false) String page,
              @RequestParam(required = false) String size) {
        actor(authentication);
        int parsedPage = page == null ? 0 : nonNegative(page, "page");
        int parsedSize = size == null ? 20 : nonNegative(size, "size");
        var result = service.list(parsedPage, parsedSize);
        return new Page(result.content().stream().map(Room::from).toList(), result.page(), result.size(), result.totalElements());
    }

    @PostMapping
    ResponseEntity<Room> create(Authentication authentication, @RequestBody Map<String, Object> request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Room.from(service.create(actor(authentication), request)));
    }

    @PatchMapping("/{roomId}")
    Room patch(Authentication authentication, @PathVariable String roomId, @RequestBody Map<String, Object> request) {
        long actorId = actor(authentication);
        return Room.from(service.patch(actorId, positiveId(roomId), request));
    }

    @PatchMapping("/{roomId}/status")
    Room status(Authentication authentication, @PathVariable String roomId, @RequestBody Map<String, Object> request) {
        long actorId = actor(authentication);
        return Room.from(service.changeStatus(actorId, positiveId(roomId), request));
    }

    private static long actor(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) throw new RoomAdminAuthenticationRequired();
        if (auth.getAuthorities().stream().noneMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) throw new RoomAdminAccessDenied();
        try { return positiveId(auth.getName()); }
        catch (RoomAdminInputException error) { throw new RoomAdminAuthenticationRequired(); }
    }

    private static long positiveId(String raw) {
        if (raw == null || !raw.matches("[1-9][0-9]*")) throw new RoomAdminInputException("roomId");
        try { return Long.parseLong(raw); }
        catch (NumberFormatException error) { throw new RoomAdminInputException("roomId"); }
    }

    private static int nonNegative(String raw, String field) {
        if (!raw.matches("[0-9]+")) throw new RoomAdminInputException(field);
        try { return Integer.parseInt(raw); }
        catch (NumberFormatException error) { throw new RoomAdminInputException(field); }
    }

    record Room(String id, String name, String location, int capacity, String description, String status,
                Instant createdAt, Instant updatedAt) {
        static Room from(RoomAdminService.RoomData data) {
            return new Room(Long.toString(data.id()), data.name(), data.location(), data.capacity(), data.description(),
                    data.status(), data.createdAt(), data.updatedAt());
        }
    }
    record Page(List<Room> content, int page, int size, long totalElements) {}
}

final class RoomAdminAuthenticationRequired extends RuntimeException {}
final class RoomAdminAccessDenied extends RuntimeException {}
