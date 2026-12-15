package com.studyroom.room.query;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rooms")
class RoomQueryController {
    private final RoomQueryService service;

    RoomQueryController(RoomQueryService service) { this.service = service; }

    @GetMapping
    RoomQueryService.RoomPage list(@RequestParam(required = false) String page,
                                   @RequestParam(required = false) String size) {
        int parsedPage = page == null ? 0 : nonNegativeInt(page);
        int parsedSize = size == null ? 20 : nonNegativeInt(size);
        if (parsedSize < 1 || parsedSize > 100) throw new InvalidRoomQuery();
        return service.list(parsedPage, parsedSize);
    }

    @GetMapping("/{roomId}")
    RoomQueryService.RoomDetail detail(@PathVariable String roomId) {
        if (!roomId.matches("[1-9][0-9]*")) throw new InvalidRoomQuery();
        try {
            return service.detail(Long.parseLong(roomId));
        } catch (NumberFormatException e) {
            throw new InvalidRoomQuery();
        }
    }

    private static int nonNegativeInt(String value) {
        if (!value.matches("[0-9]+")) throw new InvalidRoomQuery();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new InvalidRoomQuery();
        }
    }
}
