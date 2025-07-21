package studio.jiangnan.common.core;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.NoArgsConstructor;

import java.io.Serializable;

// T是泛型，代表data字段的类型
@NoArgsConstructor
public class R<T> implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final int SUCCESS_CODE = 200;

    private int code;
    private String message;
    private T data;

    // --- 构造方法 ---
    private R(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    // --- 静态工厂方法 ---
    public static <T> R<T> success() {
        return new R<>(200, "操作成功", null);
    }

    public static <T> R<T> success(String message) {
        return new R<>(200, message, null);
    }

    public static <T> R<T> success(T data) {
        return new R<>(200, "操作成功", data);
    }

    public static <T> R<T> success(String message, T data) {
        return new R<>(200, message, data);
    }

    public static <T> R<T> fail(int code, String message) {
        return new R<>(code, message, null);
    }

    public static <T> R<T> fail(String message) {
        // 默认业务失败码为 500
        return new R<>(500, message, null);
    }

    // --- Getter 和 Setter ---
    public int getCode() { return code; }
    public void setCode(int code) { this.code = code; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public T getData() { return data; }
    public void setData(T data) { this.data = data; }

    // ==================== [START OF CHANGE] ====================
    /**
     * 判断当前响应是否为成功状态。
     * @return 如果 code 是 200，则返回 true，否则返回 false。
     */
    @JsonIgnore // 这个注解告诉 Jackson 在序列化为JSON时忽略这个方法
    public boolean isSuccess() {
        return this.code == SUCCESS_CODE;
    }
}