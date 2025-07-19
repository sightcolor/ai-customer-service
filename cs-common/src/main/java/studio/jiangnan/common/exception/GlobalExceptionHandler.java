package studio.jiangnan.common.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import studio.jiangnan.common.core.R;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 业务异常处理器
     * @param e ServiceException
     * @return ResponseEntity<R>
     */
    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<R<Void>> handleServiceException(ServiceException e) {
        // 从异常中获取我们之前设置的HTTP状态码，如果没有则默认为500
        HttpStatus status = e.getCode() != null ? HttpStatus.resolve(e.getCode()) : HttpStatus.INTERNAL_SERVER_ERROR;
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }

        // 创建统一的响应体 R
        R<Void> body = R.fail(e.getCode(), e.getMessage());

        // 使用 ResponseEntity 来封装响应体和HTTP状态码
        return new ResponseEntity<>(body, status);
    }

    /**
     * 处理参数校验异常
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        BindingResult result = e.getBindingResult();
        String message = result.getFieldError().getDefaultMessage(); // 获取第一个错误信息
        log.warn("参数校验失败: {}", message);
        return R.fail(400, message);
    }

    /**
     * 处理其他所有未捕获的异常
     */
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public R<Void> handleAllExceptions(Exception e) {
        log.error("系统内部异常", e);
        return R.fail(500, "服务器内部错误，请联系管理员");
    }
}