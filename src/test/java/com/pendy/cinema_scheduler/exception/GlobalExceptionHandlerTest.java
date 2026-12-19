package com.pendy.cinema_scheduler.exception;

import org.springframework.dao.DataIntegrityViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    @Test
    void dataValidationExceptionReturnsBadRequestMessageBody() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ResponseEntity<Map<String, String>> response = handler.handleDataValidationException(
                new DataValidationException("存在多筆同名的在職員工：王小明，請先至員工管理確認資料")
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(
                "存在多筆同名的在職員工：王小明，請先至員工管理確認資料",
                response.getBody().get("message")
        );
    }

    @Test
    void dataIntegrityViolationReturnsBadRequestMessageBody() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ResponseEntity<Map<String, String>> response = handler.handleDataIntegrityViolationException(
                new DataIntegrityViolationException("constraint failed")
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(
                "匯入資料與資料庫限制衝突，請確認 Excel 內容是否重複或與既有資料衝突",
                response.getBody().get("message")
        );
    }
}
