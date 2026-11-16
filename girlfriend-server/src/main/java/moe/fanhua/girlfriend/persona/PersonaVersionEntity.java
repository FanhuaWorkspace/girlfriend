package moe.fanhua.girlfriend.persona;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "persona_versions")
public class PersonaVersionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "persona_id", nullable = false)
    private Long personaId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "config", nullable = false, columnDefinition = "json")
    private String config;

    @Column(name = "change_note", length = 255)
    private String changeNote;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PersonaVersionEntity() {
    }

    public PersonaVersionEntity(Long personaId, int version, String config, String changeNote) {
        this.personaId = personaId;
        this.version = version;
        this.config = config;
        this.changeNote = changeNote;
        this.createdAt = Instant.now();
    }

    public int getVersion() {
        return version;
    }

    public String getConfig() {
        return config;
    }

    public String getChangeNote() {
        return changeNote;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
