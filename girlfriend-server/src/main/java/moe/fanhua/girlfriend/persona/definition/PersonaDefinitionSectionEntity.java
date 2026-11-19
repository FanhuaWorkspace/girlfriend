package moe.fanhua.girlfriend.persona.definition;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 角色定义章节。未知章节也会保存（isKnown=false），保证内容不丢失。
 */
@Entity
@Table(name = "persona_definition_sections")
public class PersonaDefinitionSectionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "version_id", nullable = false)
    private Long versionId;

    @Column(name = "section_key", nullable = false, length = 64)
    private String sectionKey;

    @Column(name = "section_title", length = 200)
    private String sectionTitle;

    @Column(name = "section_content", nullable = false, columnDefinition = "mediumtext")
    private String sectionContent;

    @Column(name = "section_order", nullable = false)
    private int sectionOrder;

    @Column(name = "is_known", nullable = false)
    private boolean known;

    protected PersonaDefinitionSectionEntity() {
    }

    public static PersonaDefinitionSectionEntity create(Long versionId, String key, String title,
                                                        String content, int order, boolean known) {
        PersonaDefinitionSectionEntity e = new PersonaDefinitionSectionEntity();
        e.versionId = versionId;
        e.sectionKey = key;
        e.sectionTitle = title;
        e.sectionContent = content;
        e.sectionOrder = order;
        e.known = known;
        return e;
    }

    public Long getId() {
        return id;
    }

    public Long getVersionId() {
        return versionId;
    }

    public String getSectionKey() {
        return sectionKey;
    }

    public String getSectionTitle() {
        return sectionTitle;
    }

    public String getSectionContent() {
        return sectionContent;
    }

    public int getSectionOrder() {
        return sectionOrder;
    }

    public boolean isKnown() {
        return known;
    }
}
