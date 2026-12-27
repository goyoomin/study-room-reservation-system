package com.studyroom.closure;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/admin/closures")
class ClosureController {
    private static final JsonMapper MAPPER = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final ClosureService service;
    private final ClosureInputs inputs = new ClosureInputs();
    ClosureController(ClosureService service) { this.service = service; }
    @GetMapping
    ResponseEntity<ClosureService.Page> list(@RequestParam(required = false) String page, @RequestParam(required = false) String size,
            @RequestParam(required = false) String roomId, @RequestParam(required = false) String status) {
        int p = number(page, 0, Integer.MAX_VALUE); int s = number(size, 20, 100);
        if (s == 0 || (status != null && !status.equals("ACTIVE") && !status.equals("RELEASED"))) throw new ClosureInvalid();
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.list(p, s, roomId == null ? null : ClosureInputs.id(roomId), status));
    }
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ClosureService.Data> create(Authentication auth, @RequestBody String raw) {
        try {
            Map<String, Object> request = MAPPER.readValue(raw, new TypeReference<>() {});
            return ResponseEntity.status(HttpStatus.CREATED).header("Cache-Control", "no-store").body(service.create(actor(auth), inputs.create(request)));
        } catch (JacksonException error) { throw new ClosureInvalid(); }
    }
    @DeleteMapping("/{closureId}")
    ResponseEntity<Void> release(Authentication auth, @PathVariable String closureId) {
        service.release(actor(auth), ClosureInputs.id(closureId));
        return ResponseEntity.noContent().header("Cache-Control", "no-store").build();
    }
    private static long actor(Authentication auth) { return ClosureInputs.id(auth == null ? null : auth.getName()); }
    private static int number(String value, int fallback, int max) {
        if (value == null) return fallback;
        if (!value.matches("[0-9]+")) throw new ClosureInvalid();
        try { int number = Integer.parseInt(value); if (number > max) throw new ClosureInvalid(); return number; }
        catch (NumberFormatException error) { throw new ClosureInvalid(); }
    }
}
