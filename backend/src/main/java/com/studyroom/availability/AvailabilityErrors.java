package com.studyroom.availability;

import com.studyroom.common.error.ProblemWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.databind.ObjectMapper;

@RestControllerAdvice(assignableTypes = AvailabilityController.class)
class AvailabilityErrors {
    private final ObjectMapper mapper;
    AvailabilityErrors(ObjectMapper mapper) { this.mapper = mapper; }
    @ExceptionHandler(AvailabilityController.InvalidQuery.class)
    void invalid(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "룸 주소와 이용 날짜를 확인해 주세요.");
    }
    @ExceptionHandler(AvailabilityDateOutOfRange.class)
    void range(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, HttpStatus.BAD_REQUEST, "INVALID_RESERVATION_TIME", "예약 가능한 기간 안의 날짜를 선택해 주세요.");
    }
    @ExceptionHandler(AvailabilityService.MissingRoom.class)
    void missing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "스터디룸을 찾을 수 없습니다.");
    }
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    void unavailable(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_TEMPORARILY_UNAVAILABLE", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
    }
    @ExceptionHandler(Exception.class)
    void internal(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "시간 정보를 불러오지 못했습니다.");
    }
    private void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code, String message) throws IOException {
        ProblemWriter.write(mapper, request, response, status, code, message, List.of(), 0);
    }
}
