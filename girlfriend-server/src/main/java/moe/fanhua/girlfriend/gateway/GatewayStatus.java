package moe.fanhua.girlfriend.gateway;

import java.time.Instant;

/**
 * 网关状态快照。
 */
public record GatewayStatus(
        String type,
        boolean connected,
        String selfId,
        Instant lastEventAt,
        String detail) {
}
