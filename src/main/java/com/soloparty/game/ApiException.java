package com.soloparty.game;

/** 사용자에게 그대로 보여 줄 메시지를 가진 예외. {"error": message} 로 응답된다. */
public class ApiException extends RuntimeException {

    private final int status;
    /** 화면이 메시지 대신 전용 팝업을 띄워야 할 때 쓰는 구분값 (예: same_gender). 없으면 null */
    private final String code;

    public ApiException(int status, String message) {
        this(status, message, null);
    }

    public ApiException(int status, String message, String code) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static ApiException badRequest(String message) { return new ApiException(400, message); }
    public static ApiException unauthorized(String message) { return new ApiException(401, message); }
    public static ApiException notFound(String message) { return new ApiException(404, message); }
    public static ApiException conflict(String message) { return new ApiException(409, message); }
}
