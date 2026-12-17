package campus.reservation.web;

import org.springframework.http.HttpStatus;

public class BusinessException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final Object data;
    public BusinessException(HttpStatus status, String code, String message) {
        this(status,code,message,null);
    }
    public BusinessException(HttpStatus status, String code, String message, Object data) {
        super(message);
        this.data = data;
        this.status = status;
        this.code = code;
    }
    public HttpStatus status() { return status; }
    public Object data() { return data; }
    public String code() { return code; }
}
