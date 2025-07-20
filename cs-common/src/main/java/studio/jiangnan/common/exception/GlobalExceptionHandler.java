package studio.jiangnan.common.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import studio.jiangnan.common.core.R;

@RestControllerAdvice
public class GlobalExceptionHandler {
    /**
     * 权限不足异常处理器
     * 当 @PreAuthorize 注解验证失败时，会抛出此异常。
     * @param e AccessDeniedException
     * @return 403 Forbidden 响应
     */
    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN) // 直接使用注解设置HTTP状态码
    public R<Void> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("权限校验失败: {}", e.getMessage());
        return R.fail(HttpStatus.FORBIDDEN.value(), "权限不足，您无权访问此资源");
    }

    /**
     * 认证失败异常处理器
     * 当JWT无效、过期、被篡改或用户不存在时，在认证流程中会抛出此异常。
     * @param e AuthenticationException
     * @return 401 Unauthorized 响应
     */
    @ExceptionHandler(AuthenticationException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED) // 直接使用注解设置HTTP状态码
    public R<Void> handleAuthenticationException(AuthenticationException e) {
        log.warn("用户认证失败: {}", e.getMessage());
        return R.fail(HttpStatus.UNAUTHORIZED.value(), "认证失败或令牌无效，请重新登录");
    }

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