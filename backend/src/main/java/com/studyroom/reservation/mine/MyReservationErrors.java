package com.studyroom.reservation.mine;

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

@RestControllerAdvice(assignableTypes=MyReservationController.class)
class MyReservationErrors {
    private final ObjectMapper mapper;
    MyReservationErrors(ObjectMapper mapper) { this.mapper = mapper; }
    @ExceptionHandler(InvalidMyReservationQuery.class)
    void invalid(HttpServletRequest req, HttpServletResponse res) throws IOException { write(req,res,HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","요청 값을 확인해 주세요."); }
    @ExceptionHandler(MissingMyReservationAuth.class)
    void auth(HttpServletRequest req, HttpServletResponse res) throws IOException { write(req,res,HttpStatus.UNAUTHORIZED,"AUTHENTICATION_REQUIRED","로그인이 필요합니다."); }
    @ExceptionHandler(ReservationMissing.class)
    void missing(HttpServletRequest req, HttpServletResponse res) throws IOException { write(req,res,HttpStatus.NOT_FOUND,"RESERVATION_NOT_FOUND","예약을 찾을 수 없습니다."); }
    @ExceptionHandler(ReservationAlreadyStarted.class)
    void started(HttpServletRequest req, HttpServletResponse res) throws IOException { write(req,res,HttpStatus.CONFLICT,"RESERVATION_ALREADY_STARTED","이미 시작된 예약은 취소할 수 없습니다."); }
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    void database(HttpServletRequest req, HttpServletResponse res) throws IOException { write(req,res,HttpStatus.SERVICE_UNAVAILABLE,"SERVICE_TEMPORARILY_UNAVAILABLE","일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."); }
    @ExceptionHandler(Exception.class)
    void other(HttpServletRequest req, HttpServletResponse res) throws IOException { write(req,res,HttpStatus.INTERNAL_SERVER_ERROR,"INTERNAL_SERVER_ERROR","요청을 처리하지 못했습니다."); }
    private void write(HttpServletRequest req, HttpServletResponse res, HttpStatus status, String code, String text) throws IOException {
        ProblemWriter.write(mapper,req,res,status,code,text,List.of(),0);
    }
}
