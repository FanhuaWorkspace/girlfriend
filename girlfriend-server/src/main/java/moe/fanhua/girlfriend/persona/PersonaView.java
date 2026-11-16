package moe.fanhua.girlfriend.persona;

/**
 * 人格对外视图。
 */
public record PersonaView(String publicId, String name, int version, boolean enabled, PersonaConfig config) {
}
