package com.studyroom.admin.reservations;

import com.studyroom.common.error.ProblemWriter;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

@RestControllerAdvice(assignableTypes=AdminReservationController.class)
class AdminReservationErrors {
    private final ObjectMapper mapper;
    AdminReservationErrors(ObjectMapper mapper){this.mapper=mapper;}
    @ExceptionHandler(AdminReservationQuery.InvalidQuery.class)
    void invalid(HttpServletRequest req,HttpServletResponse res) throws IOException {
        write(req,res,HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","검색 조건을 확인해 주세요.");
    }
    @ExceptionHandler({TransientDataAccessException.class,DataAccessResourceFailureException.class,TransactionException.class})
    void unavailable(HttpServletRequest req,HttpServletResponse res) throws IOException {
        write(req,res,HttpStatus.SERVICE_UNAVAILABLE,"SERVICE_TEMPORARILY_UNAVAILABLE","예약 현황을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.");
    }
    @ExceptionHandler(Exception.class)
    void internal(HttpServletRequest req,HttpServletResponse res) throws IOException {
        write(req,res,HttpStatus.INTERNAL_SERVER_ERROR,"INTERNAL_SERVER_ERROR","예약 현황을 불러오지 못했습니다.");
    }
    void write(HttpServletRequest req,HttpServletResponse res,HttpStatus status,String code,String message)throws IOException {
        ProblemWriter.write(mapper,req,res,status,code,message,List.of(),0);
    }
}
