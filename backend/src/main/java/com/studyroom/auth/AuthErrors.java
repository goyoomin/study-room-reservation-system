package com.studyroom.auth;

import java.io.IOException;
import java.util.List;
import com.studyroom.common.error.ProblemWriter;
import jakarta.servlet.http.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.studyroom.auth")
public class AuthErrors {
    private final ObjectMapper mapper;
    public AuthErrors(ObjectMapper mapper) { this.mapper = mapper; }
    @ExceptionHandler(AuthFailure.class)
    void domain(AuthFailure e, HttpServletRequest req, HttpServletResponse res) throws IOException {
        ProblemWriter.write(mapper, req, res, e.status(), e.code(), e.getMessage(), e.fields(), e.retryAfter());
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    void malformed(HttpServletRequest req, HttpServletResponse res) throws IOException {
        ProblemWriter.write(mapper, req, res, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "요청 형식을 확인해 주세요.", List.of(), 0);
    }
    @ExceptionHandler(DataAccessException.class)
    void unavailable(HttpServletRequest req, HttpServletResponse res) throws IOException {
        ProblemWriter.write(mapper, req, res, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_TEMPORARILY_UNAVAILABLE", "잠시 후 다시 시도해 주세요.", List.of(), 0);
    }
    @ExceptionHandler(Exception.class)
    void unexpected(HttpServletRequest req, HttpServletResponse res) throws IOException {
        ProblemWriter.write(mapper, req, res, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "요청을 처리하지 못했습니다.", List.of(), 0);
    }
}
