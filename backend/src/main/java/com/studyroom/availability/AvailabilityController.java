package com.studyroom.availability;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AvailabilityController {
    private final AvailabilityService service;
    AvailabilityController(AvailabilityService service) { this.service = service; }

    @GetMapping(value = "/api/v1/rooms/{roomId}/availability", produces = "application/json")
    ResponseEntity<AvailabilityService.Response> get(@PathVariable String roomId, @RequestParam(required = false) String date) {
        if (!roomId.matches("[1-9][0-9]*") || date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new InvalidQuery();
        }
        long id;
        LocalDate parsed;
        try {
            id = Long.parseLong(roomId);
            parsed = LocalDate.parse(date);
        } catch (NumberFormatException | DateTimeParseException exception) {
            throw new InvalidQuery();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(id, parsed));
    }
    static final class InvalidQuery extends RuntimeException {}
}
