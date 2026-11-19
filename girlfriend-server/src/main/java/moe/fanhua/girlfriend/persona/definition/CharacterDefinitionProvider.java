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

    /** 按 key 取章节正文；不存在返回空。 */
    public Optional<String> section(String personaPublicId, String sectionKey) {
        return current(personaPublicId).flatMap(detail -> detail.sections().stream()
                .filter(s -> s.key().equals(sectionKey))
                .map(CharacterDefinitionService.SectionView::content)
                .findFirst());
    }

    /** 所有自定义/未识别章节，便于上层决定如何注入。 */
    public java.util.List<CharacterDefinitionService.SectionView> unknownSections(String personaPublicId) {
        return current(personaPublicId)
                .map(detail -> detail.sections().stream().filter(s -> !s.known()).toList())
                .orElseGet(java.util.List::of);
    }
}
