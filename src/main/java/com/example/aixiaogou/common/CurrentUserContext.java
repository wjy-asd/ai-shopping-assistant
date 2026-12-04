package com.example.aixiaogou.common;

/**
 * 当前认证请求上下文。缺失身份时必须拒绝，禁止回退到演示用户。
 */
public final class CurrentUserContext {

    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> MEMORY_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> REQUEST_ID = new ThreadLocal<>();

    private CurrentUserContext() {
    }

    public static long getUserId() {
        return requireUserId();
    }

    /** 受保护业务入口使用；未经过 JWT Filter 的请求不能访问用户资源。 */
    public static long requireUserId() {
        Long userId = USER_ID.get();
        if (userId == null) {
            throw new DomainException(401, "请先登录");
        }
        return userId;
    }

    public static void setUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId 必须为正数");
        }
        USER_ID.set(userId);
    }

    public static void clear() {
        USER_ID.remove();
        MEMORY_ID.remove();
        REQUEST_ID.remove();
    }

    public static void setMemoryId(String memoryId) { MEMORY_ID.set(memoryId); }
    public static String getMemoryId() { return MEMORY_ID.get(); }
    public static String requireMemoryId() {
        String memoryId = MEMORY_ID.get();
        if (memoryId == null || memoryId.isBlank()) throw new DomainException(400, "缺少有效会话标识");
        return memoryId;
    }
    public static void setRequestId(String requestId) { REQUEST_ID.set(requestId); }
    public static String requireRequestId() {
        String requestId = REQUEST_ID.get();
        if (requestId == null || requestId.isBlank()) throw new DomainException(500, "缺少服务端请求标识");
        return requestId;
    }

    /** 将原始会话 ID 绑定到当前用户，避免不同用户共享会话历史。 */
    public static String memoryKey(String memoryId) {
        String normalized = memoryId == null || memoryId.isBlank() ? "default" : memoryId;
        return requireUserId() + ":" + normalized;
    }
}
