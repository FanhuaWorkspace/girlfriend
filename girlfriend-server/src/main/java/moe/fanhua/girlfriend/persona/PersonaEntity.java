package moe.fanhua.girlfriend.persona;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "personas")
public class PersonaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26)
    private String publicId;

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    @Column(name = "config", nullable = false, columnDefinition = "json")
    private String config;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PersonaEntity() {
    }

    public Long getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public String getName() {
        return name;
    }

    public String getConfig() {
        return config;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** 创建新角色（角色包导入用）。currentVersion 从 0 开始，首次 applyConfig 后为 1。 */
    public static PersonaEntity create(String publicId, String name, String configJson, boolean enabled) {
        PersonaEntity e = new PersonaEntity();
        e.publicId = publicId;
        e.name = name;
        e.config = configJson;
        e.currentVersion = 0;
        e.enabled = enabled;
        e.createdAt = Instant.now();
        e.updatedAt = Instant.now();
        return e;
    }

    public void enable() {
        this.enabled = true;
        this.updatedAt = Instant.now();
    }

    public void disable() {
        this.enabled = false;
        this.updatedAt = Instant.now();
    }

    public void applyConfig(String name, String configJson) {
        this.name = name;
        this.config = configJson;
        this.currentVersion = this.currentVersion + 1;
        this.updatedAt = Instant.now();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.updatedAt = Instant.now();
    }
}
