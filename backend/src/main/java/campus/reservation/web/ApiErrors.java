package campus.reservation.web;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class ApiErrors {
    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ApiResponse<Object>> business(BusinessException ex, HttpServletRequest request) {
        return ResponseEntity.status(ex.status()).body(new ApiResponse<>(ex.code(), ex.getMessage(), ex.data(), TraceFilter.id(request)));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResponse<Void>> malformed(HttpServletRequest request) {
        return ResponseEntity.badRequest().body(new ApiResponse<>("INVALID_INPUT","请求参数格式不正确",null,TraceFilter.id(request)));
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    ResponseEntity<ApiResponse<Void>> contention(HttpServletRequest request) {
        return ResponseEntity.status(409).body(new ApiResponse<>("RETRY_CONFLICT","数据正在更新，请稍后重试",null,TraceFilter.id(request)));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> unexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse error) {
            return ResponseEntity.status(error.getStatusCode()).body(new ApiResponse<>("HTTP_" + error.getStatusCode().value(), "请求无法处理", null, TraceFilter.id(request)));
        }
        log.error("Request failed: {}", TraceFilter.id(request), ex);
        return ResponseEntity.internalServerError().body(new ApiResponse<>("INTERNAL_ERROR", "服务暂时不可用", null, TraceFilter.id(request)));
    }
}
