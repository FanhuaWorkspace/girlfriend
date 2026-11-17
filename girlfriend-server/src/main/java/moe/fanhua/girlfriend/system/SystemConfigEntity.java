package moe.fanhua.girlfriend.system;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "system_configs")
public class SystemConfigEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "config_key", nullable = false, length = 128)
    private String configKey;

    @Column(name = "config_value", nullable = false, columnDefinition = "text")
    private String configValue;

    @Column(name = "value_type", nullable = false, length = 32)
    private String valueType;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SystemConfigEntity() {
    }

    public static SystemConfigEntity create(String key, String value, String type) {
        SystemConfigEntity e = new SystemConfigEntity();
        e.configKey = key;
        e.configValue = value;
        e.valueType = type;
        e.updatedAt = Instant.now();
        return e;
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getConfigValue() {
        return configValue;
    }

    public void setConfigValue(String configValue) {
        this.configValue = configValue;
        this.updatedAt = Instant.now();
    }
}
