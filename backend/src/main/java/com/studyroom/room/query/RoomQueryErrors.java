package com.studyroom.room.query;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = RoomQueryController.class)
class RoomQueryErrors {
    @ExceptionHandler(InvalidRoomQuery.class)
    ResponseEntity<ProblemDetail> invalid(HttpServletRequest request) {
        return problem(request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "요청 값을 확인해 주세요.");
    }

    @ExceptionHandler(RoomNotFound.class)
    ResponseEntity<ProblemDetail> missing(HttpServletRequest request) {
        return problem(request, HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "스터디룸을 찾을 수 없습니다.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<ProblemDetail> unavailable(HttpServletRequest request) {
        return problem(request, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_TEMPORARILY_UNAVAILABLE", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> internal(HttpServletRequest request) {
        return problem(request, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
    }

    private ResponseEntity<ProblemDetail> problem(HttpServletRequest request, HttpStatus status, String code, String message) {
        var problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setType(URI.create("about:blank"));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("message", message);
        problem.setProperty("fieldErrors", List.of());
        problem.setProperty("traceId", UUID.randomUUID().toString());
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("Cache-Control", "no-store").body(problem);
    }
}
