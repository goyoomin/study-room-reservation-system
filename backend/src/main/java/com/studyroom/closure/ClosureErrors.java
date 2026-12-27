package com.studyroom.closure;

import com.studyroom.room.locking.RoomLockNotFound;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = ClosureController.class)
class ClosureErrors {
    @ExceptionHandler({ClosureInvalid.class, HttpMessageNotReadableException.class}) ResponseEntity<ProblemDetail> invalid(HttpServletRequest r) { return problem(r, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "요청 값을 확인해 주세요."); }
    @ExceptionHandler(ClosureMissing.class) ResponseEntity<ProblemDetail> missing(HttpServletRequest r) { return problem(r, HttpStatus.NOT_FOUND, "CLOSURE_NOT_FOUND", "운영 제한을 찾을 수 없습니다."); }
    @ExceptionHandler(RoomLockNotFound.class) ResponseEntity<ProblemDetail> room(HttpServletRequest r) { return problem(r, HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "스터디룸을 찾을 수 없습니다."); }
    @ExceptionHandler(ClosureRoomInactive.class) ResponseEntity<ProblemDetail> inactive(HttpServletRequest r) { return problem(r, HttpStatus.CONFLICT, "ROOM_INACTIVE", "비활성 스터디룸입니다."); }
    @ExceptionHandler(ClosureConflict.class) ResponseEntity<ProblemDetail> conflict(HttpServletRequest r) { return problem(r, HttpStatus.CONFLICT, "CLOSURE_CONFLICT", "해당 시간에 예약 또는 제한이 있습니다."); }
    @ExceptionHandler({DataAccessException.class, TransactionException.class}) ResponseEntity<ProblemDetail> database(Exception error, HttpServletRequest r) {
        if (exclusion(error)) return conflict(r);
        if (temporary(error)) return problem(r, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_TEMPORARILY_UNAVAILABLE", "일시적인 오류가 발생했습니다.");
        return problem(r, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "요청을 처리하지 못했습니다.");
    }
    @ExceptionHandler(Exception.class) ResponseEntity<ProblemDetail> internal(HttpServletRequest r) { return problem(r, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "요청을 처리하지 못했습니다."); }
    private boolean temporary(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof TransientDataAccessException || current instanceof DataAccessResourceFailureException) return true;
            if (current instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && (state.startsWith("08") || state.equals("55P03") || state.equals("40P01") || state.equals("57014"))) return true;
            }
        }
        return false;
    }
    private boolean exclusion(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (!(current instanceof SQLException sql) || !"23P01".equals(sql.getSQLState()) || !"org.postgresql.util.PSQLException".equals(current.getClass().getName())) continue;
            try { Object detail = current.getClass().getMethod("getServerErrorMessage").invoke(current);
                if (detail != null && "closures_room_active_no_overlap".equals(detail.getClass().getMethod("getConstraint").invoke(detail))) return true;
            } catch (ReflectiveOperationException ignored) { return false; }
        }
        return false;
    }
    private ResponseEntity<ProblemDetail> problem(HttpServletRequest r, HttpStatus status, String code, String message) {
        var p = ProblemDetail.forStatusAndDetail(status, message); p.setType(URI.create("about:blank")); p.setInstance(URI.create(r.getRequestURI()));
        p.setProperty("code", code); p.setProperty("message", message); p.setProperty("fieldErrors", List.of()); p.setProperty("traceId", UUID.randomUUID().toString());
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).header("Cache-Control", "no-store").body(p);
    }
}
