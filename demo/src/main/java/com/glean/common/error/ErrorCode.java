package com.glean.common.error;

import org.springframework.http.HttpStatus;

/**
 * 错误码总表（api-spec §7）。每个枚举项自带 code / httpStatus / 可直接展示的中文短句。
 * 只收录 M1 用得上的码；4xxx/5xxx/6xxx 属 M2 起，不在此声明。
 */
public enum ErrorCode {

    // ---------------------------------------------------------- 1xxx 认证与权限
    UNAUTHENTICATED("GLEAN-1001", HttpStatus.UNAUTHORIZED, "未登录或缺少令牌"),
    ACCESS_TOKEN_EXPIRED("GLEAN-1002", HttpStatus.UNAUTHORIZED, "登录已过期，请刷新后重试"),
    BAD_CREDENTIALS("GLEAN-1003", HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    USERNAME_TAKEN("GLEAN-1004", HttpStatus.CONFLICT, "用户名已存在"),
    REFRESH_TOKEN_INVALID("GLEAN-1005", HttpStatus.UNAUTHORIZED, "登录状态已失效，请重新登录"),
    FORBIDDEN("GLEAN-1006", HttpStatus.FORBIDDEN, "无权访问该资源"),

    // ---------------------------------------------------------- 2xxx 页面与题目
    IMAGE_FORMAT_UNSUPPORTED("GLEAN-2001", HttpStatus.BAD_REQUEST, "图片格式不支持，仅支持 jpg/png/webp"),
    IMAGE_TOO_LARGE("GLEAN-2002", HttpStatus.PAYLOAD_TOO_LARGE, "图片过大，请压缩后重传"),
    /** 软降级：建页时永不吐到 HTTP 层（answers-001 Q6），reparse 路径按 api-spec 仍为 201。 */
    NO_QUESTION_DETECTED("GLEAN-2003", HttpStatus.CREATED, "未识别到题目"),
    SPLIT_FAILED("GLEAN-2004", HttpStatus.UNPROCESSABLE_ENTITY, "重拆仍失败，请手动框选"),
    /** 软降级：建页时永不吐到 HTTP 层。 */
    TOO_MANY_QUESTIONS("GLEAN-2005", HttpStatus.CREATED, "识别题数超过上限"),
    NOT_FOUND("GLEAN-2006", HttpStatus.NOT_FOUND, "资源不存在"),
    IDEMPOTENCY_CONFLICT("GLEAN-2007", HttpStatus.CONFLICT, "幂等键冲突"),
    MERGE_INVALID("GLEAN-2008", HttpStatus.CONFLICT, "合并非法"),
    SPLIT_CROP_INVALID("GLEAN-2009", HttpStatus.BAD_REQUEST, "拆分或框选参数非法"),
    /** A114：导入文件或行内容非法（超过 5 MB / 超过 2000 行 / CSV 结构不可解析）。 */
    IMPORT_INVALID("GLEAN-2010", HttpStatus.BAD_REQUEST, "导入文件或内容非法"),
    /** A114：批次状态不允许该操作（含 error 不能 apply、非 applied 不能 rollback、超 24h 未 force）。 */
    IMPORT_STATE_INVALID("GLEAN-2011", HttpStatus.CONFLICT, "批次状态不允许该操作"),

    // ---------------------------------------------------------- 3xxx 会话与求解
    SESSION_NOT_FOUND("GLEAN-3001", HttpStatus.NOT_FOUND, "会话不存在"),
    SESSION_ARCHIVED("GLEAN-3002", HttpStatus.CONFLICT, "会话已归档或题目已结束"),
    SOLVE_BUSY("GLEAN-3003", HttpStatus.TOO_MANY_REQUESTS, "已有求解在进行，请稍后重试"),
    NEED_CLARIFY("GLEAN-3004", HttpStatus.OK, "指代不明，需澄清"),
    UPSTREAM_TIMEOUT("GLEAN-3005", HttpStatus.GATEWAY_TIMEOUT, "模型响应超时"),
    UPSTREAM_RATE_LIMIT("GLEAN-3006", HttpStatus.TOO_MANY_REQUESTS, "模型服务限流，请稍后重试"),
    CONTEXT_TOO_LONG("GLEAN-3007", HttpStatus.PAYLOAD_TOO_LARGE, "上下文超长"),
    STREAM_ABORTED("GLEAN-3008", HttpStatus.OK, "流已被客户端关闭"),

    // ---------------------------------------------------------- 9xxx 系统
    VALIDATION_FAILED("GLEAN-9001", HttpStatus.BAD_REQUEST, "参数校验失败"),
    INTERNAL_ERROR("GLEAN-9002", HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误"),
    SEDIMENT_NOT_FOUND("GLEAN-4001", HttpStatus.NOT_FOUND, "沉淀不存在"),
    SEDIMENT_STATUS_INVALID("GLEAN-4002", HttpStatus.CONFLICT, "沉淀状态不允许该操作"),
    GATE_NOT_PASSED("GLEAN-4007", HttpStatus.UNPROCESSABLE_ENTITY, "闸门未通过，不允许直接确认"),
    CARD_TITLE_DUPLICATED("GLEAN-4003", HttpStatus.CONFLICT, "卡片标题重复"),
    CARD_NOT_FOUND("GLEAN-4004", HttpStatus.NOT_FOUND, "卡片或成员不存在"),
    FOREIGN_SEDIMENT("GLEAN-4005", HttpStatus.FORBIDDEN, "包含非本人的沉淀"),
    CARD_TYPICAL_FULL("GLEAN-4006", HttpStatus.CONFLICT, "典型题已有 3 个"),
    REVIEW_ITEM_NOT_FOUND("GLEAN-5001", HttpStatus.NOT_FOUND, "复习项不存在或不属于本人"),
    REVIEW_RESULT_INVALID("GLEAN-5002", HttpStatus.BAD_REQUEST, "自评结果取值非法"),
    REVIEW_SESSION_ENDED("GLEAN-5003", HttpStatus.CONFLICT, "复习会话已结束"),
    KNOWLEDGE_POINT_NOT_FOUND("GLEAN-6001", HttpStatus.NOT_FOUND, "知识点或公共题不存在"),
    PUBLIC_READ_ONLY("GLEAN-6002", HttpStatus.METHOD_NOT_ALLOWED, "公共库只读"),
    OPTIMISTIC_LOCK("GLEAN-9003", HttpStatus.CONFLICT, "数据已被修改，请重试"),
    RATE_LIMITED("GLEAN-9004", HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试"),
    NOT_ENABLED("GLEAN-9005", HttpStatus.SERVICE_UNAVAILABLE, "功能未开通");

    private final String code;
    private final HttpStatus httpStatus;
    private final String message;

    ErrorCode(String code, HttpStatus httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public String code() {
        return code;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public String message() {
        return message;
    }
}
