package com.studyroom.reservation.create;

import com.studyroom.common.error.ProblemWriter;
import com.studyroom.reservation.extend.ExtensionFailure;
import com.studyroom.reservation.extend.InvalidReservationExtension;
import com.studyroom.reservation.extend.ReservationExtensionController;
import com.studyroom.room.locking.RoomLockNotFound;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.postgresql.util.PSQLException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

/** 트랜잭션 프록시의 flush/commit 실패도 바깥 HTTP 경계에서 처리한다. */
@RestControllerAdvice(assignableTypes = {ReservationCreateController.class, ReservationExtensionController.class})
class ReservationErrors {
    private final ObjectMapper mapper;
    ReservationErrors(ObjectMapper mapper) { this.mapper = mapper; }
    @ExceptionHandler(Exception.class)
    void handle(Exception exception, HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String code = "INTERNAL_SERVER_ERROR", message = "예약을 처리하지 못했습니다. 잠시 후 다시 확인해 주세요.";
        if (exception instanceof ReservationFailure failure) {
            status = failure.status(); code = failure.code(); message = failure.getMessage();
        } else if (exception instanceof ExtensionFailure failure) {
            status = failure.status(); code = failure.code(); message = failure.getMessage();
        } else if (exception instanceof InvalidReservationExtension) {
            status = HttpStatus.BAD_REQUEST; code = "INVALID_RESERVATION_EXTENSION"; message = "예약 연장 시간과 최대 길이를 확인해 주세요.";
        } else if (exception instanceof InvalidReservationTime) {
            status = HttpStatus.BAD_REQUEST; code = "INVALID_RESERVATION_TIME"; message = "예약 가능한 날짜와 시간을 확인해 주세요.";
        } else if (exception instanceof HttpMessageNotReadableException) {
            status = HttpStatus.BAD_REQUEST; code = "VALIDATION_ERROR"; message = "예약 요청 형식을 확인해 주세요.";
        } else if (exception instanceof RoomLockNotFound) {
            status = HttpStatus.NOT_FOUND; code = "ROOM_NOT_FOUND"; message = "스터디룸을 찾을 수 없습니다.";
        } else {
            String state = null, constraint = null;
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql) state = sql.getSQLState();
                if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null)
                    constraint = violation.getConstraintName();
                if (cause instanceof PSQLException postgres && postgres.getServerErrorMessage() != null)
                    constraint = postgres.getServerErrorMessage().getConstraint();
            }
            if ("23P01".equals(state) && ("reservations_room_active_no_overlap".equals(constraint)
                    || "reservations_member_active_no_overlap".equals(constraint))) {
                status = HttpStatus.CONFLICT;
                code = "reservations_member_active_no_overlap".equals(constraint) ? "MEMBER_RESERVATION_CONFLICT" : "RESERVATION_CONFLICT";
                message = "선택한 시간에 겹치는 예약이 있습니다.";
            } else if ("55P03".equals(state) || "40P01".equals(state) || "57014".equals(state)
                    || (state != null && state.startsWith("08"))
                    || (state == null && (exception instanceof DataAccessResourceFailureException
                        || exception instanceof TransientDataAccessException || exception instanceof CannotCreateTransactionException
                        || exception instanceof TransactionTimedOutException))) {
                status = HttpStatus.SERVICE_UNAVAILABLE; code = "SERVICE_TEMPORARILY_UNAVAILABLE";
                message = "일시적인 오류가 발생했습니다. 예약 내역을 확인한 뒤 다시 시도해 주세요.";
            }
        }
        ProblemWriter.write(mapper, request, response, status, code, message, List.of(), 0);
    }
}
