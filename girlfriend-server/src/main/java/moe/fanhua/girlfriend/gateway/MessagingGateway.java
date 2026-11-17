package moe.fanhua.girlfriend.gateway;

/**
 * 消息网关 SPI。核心业务只依赖本接口与归一化模型，不感知具体协议实现。
 */
public interface MessagingGateway {

    /** 实现标识：mock / onebot。 */
    String name();

    /** 发送一条文本消息。 */
    SendResult send(OutboundMessage message);

    /** 当前连接状态（供健康检查与后台展示）。 */
    GatewayStatus status();
}
