package moe.fanhua.girlfriend.common.api;

import org.slf4j.MDC;

/**
 * traceId 读写工具。traceId 由 {@code TraceIdFilter} 写入 MDC。
 */
public final class TraceId {

    public static final String MDC_KEY = "traceId";

    private TraceId() {
    }

    public static String current() {
        String traceId = MDC.get(MDC_KEY);
        return traceId == null ? "" : traceId;
    }
}
