package studio.jiangnan.common.core;

import java.io.Serializable;

// T是泛型，代表data字段的类型
public class R<T> implements Serializable {
    private static final long serialVersionUID = 1L;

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
}