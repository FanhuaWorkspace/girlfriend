package moe.fanhua.girlfriend.persona.definition;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 角色定义版本：保存原始输入、解析结果与状态（PENDING / ACTIVE / ARCHIVED）。
 */
@Entity
@Table(name = "persona_definition_versions")
public class PersonaDefinitionVersionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26)
    private String publicId;

    @Column(name = "persona_id", nullable = false)
    private Long personaId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "source_format", nullable = false, length = 16)
    private String sourceFormat;

    @Column(name = "raw_content", nullable = false, columnDefinition = "longtext")
    private String rawContent;

    @Column(name = "normalized", columnDefinition = "json")
    private String normalized;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    protected PersonaDefinitionVersionEntity() {
    }

    public static PersonaDefinitionVersionEntity create(String publicId, Long personaId, int versionNumber,
                                                        String sourceFormat, String rawContent, String normalized,
                                                        String contentHash, String note) {
        PersonaDefinitionVersionEntity e = new PersonaDefinitionVersionEntity();
        e.publicId = publicId;
        e.personaId = personaId;
        e.versionNumber = versionNumber;
        e.sourceFormat = sourceFormat;
        e.rawContent = rawContent;
        e.normalized = normalized;
        e.contentHash = contentHash;
        e.status = "PENDING";
        e.note = note;
        e.createdAt = Instant.now();
        return e;
    }

    public void activate() {
        this.status = "ACTIVE";
        this.activatedAt = Instant.now();
    }

    public void archive() {
        if ("ACTIVE".equals(this.status)) {
            this.status = "ARCHIVED";
        }
    }

    public Long getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public Long getPersonaId() {
        return personaId;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public String getSourceFormat() {
        return sourceFormat;
    }

    public String getRawContent() {
        return rawContent;
    }

    public String getNormalized() {
        return normalized;
    }

    public String getContentHash() {
        return contentHash;
    }

    public String getStatus() {
        return status;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }
}
