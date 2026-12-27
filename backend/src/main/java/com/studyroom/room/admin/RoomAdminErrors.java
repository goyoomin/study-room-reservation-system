package com.studyroom.room.admin;

import com.studyroom.room.locking.RoomLockNotFound;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = RoomAdminController.class)
class RoomAdminErrors {
    @ExceptionHandler({RoomAdminInputException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ProblemDetail> invalid(HttpServletRequest req) {
        return problem(req, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "요청 값을 확인해 주세요.");
    }
    @ExceptionHandler(RoomAdminAuthenticationRequired.class)
    ResponseEntity<ProblemDetail> unauthenticated(HttpServletRequest req) {
        return problem(req, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "로그인이 필요합니다.");
    }
    @ExceptionHandler(RoomAdminAccessDenied.class)
    ResponseEntity<ProblemDetail> forbidden(HttpServletRequest req) {
        return problem(req, HttpStatus.FORBIDDEN, "ACCESS_DENIED", "접근 권한이 없습니다.");
    }
    @ExceptionHandler(RoomLockNotFound.class)
    ResponseEntity<ProblemDetail> missing(HttpServletRequest req) {
        return problem(req, HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "스터디룸을 찾을 수 없습니다.");
    }
    @ExceptionHandler(RoomCapacityConflict.class)
    ResponseEntity<ProblemDetail> capacity(HttpServletRequest req) {
        return problem(req, HttpStatus.CONFLICT, "ROOM_CAPACITY_EXCEEDED", "기존 예약 인원보다 정원을 줄일 수 없습니다.");
    }
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<ProblemDetail> database(Exception error, HttpServletRequest req) {
        if (isDuplicateRoomName(error)) return problem(req, HttpStatus.CONFLICT, "ROOM_NAME_DUPLICATED", "이미 사용 중인 룸 이름입니다.");
        if (error instanceof DataIntegrityViolationException) return problem(req, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
        return problem(req, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_TEMPORARILY_UNAVAILABLE", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> internal(HttpServletRequest req) {
        return problem(req, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
    }

    /** PostgreSQL의 실제 위반 인덱스만 판별한다. 드라이버는 런타임 의존성이다. */
    private static boolean isDuplicateRoomName(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (!(current instanceof SQLException sql) || !"23505".equals(sql.getSQLState())
                    || !"org.postgresql.util.PSQLException".equals(current.getClass().getName())) continue;
            try {
                Object detail = current.getClass().getMethod("getServerErrorMessage").invoke(current);
                if (detail != null && "rooms_normalized_name_unique".equals(detail.getClass().getMethod("getConstraint").invoke(detail))) return true;
            } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException ignored) {
                return false;
            }
        }
        return false;
    }

    private ResponseEntity<ProblemDetail> problem(HttpServletRequest req, HttpStatus status, String code, String message) {
        var problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setType(URI.create("about:blank"));
        problem.setInstance(URI.create(req.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("message", message);
        problem.setProperty("fieldErrors", List.of());
        problem.setProperty("traceId", UUID.randomUUID().toString());
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("Cache-Control", "no-store").body(problem);
    }
}
