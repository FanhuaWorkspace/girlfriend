package moe.fanhua.girlfriend.persona.definition;

import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 供 AI Core 读取角色定义的入口（本期只提供读取，不改变对话行为）。
 */
@Component
public class CharacterDefinitionProvider {

    private final CharacterDefinitionService service;

    public CharacterDefinitionProvider(CharacterDefinitionService service) {
        this.service = service;
    }

    /** 当前生效定义（含原文与章节）。 */
    public Optional<CharacterDefinitionService.VersionDetail> current(String personaPublicId) {
        try {
            return Optional.of(service.current(personaPublicId));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /** 全部章节（含 custom），按定义顺序。 */
    public java.util.List<CharacterDefinitionService.SectionView> sections(String personaPublicId) {
        return current(personaPublicId)
                .map(CharacterDefinitionService.VersionDetail::sections)
                .orElseGet(java.util.List::of);
    }

    /**
     * 按 key 取章节正文。
     * custom 章节现在有唯一 key（custom:标题）；为兼容旧调用，key 传 "custom" 时返回第一条自定义章节。
     */
    public Optional<String> section(String personaPublicId, String sectionKey) {
        java.util.List<CharacterDefinitionService.SectionView> all = sections(personaPublicId);
        Optional<String> exact = all.stream()
                .filter(s -> s.key().equals(sectionKey))
                .map(CharacterDefinitionService.SectionView::content)
                .findFirst();
        if (exact.isPresent() || !"custom".equals(sectionKey)) {
            return exact;
        }
        return all.stream()
                .filter(s -> !s.known())
                .map(CharacterDefinitionService.SectionView::content)
                .findFirst();
    }

    /** 所有自定义/未识别章节，便于上层决定如何注入。 */
    public java.util.List<CharacterDefinitionService.SectionView> unknownSections(String personaPublicId) {
        return current(personaPublicId)
                .map(detail -> detail.sections().stream().filter(s -> !s.known()).toList())
                .orElseGet(java.util.List::of);
    }
}
