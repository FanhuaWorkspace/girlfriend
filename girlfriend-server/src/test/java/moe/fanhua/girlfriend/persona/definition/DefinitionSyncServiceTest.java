package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefinitionSyncServiceTest {

    private PersonaDefinitionVersionRepository versionRepository;
    private PersonaDefinitionSectionRepository sectionRepository;
    private DefinitionSyncService service;
    private PersonaEntity persona;
    private String configJson;

    @BeforeEach
    void setUp() {
        versionRepository = mock(PersonaDefinitionVersionRepository.class);
        sectionRepository = mock(PersonaDefinitionSectionRepository.class);
        service = new DefinitionSyncService(versionRepository, sectionRepository);

        PersonaConfig config = new PersonaConfig("小满", "背景", java.util.List.of("a", "b", "c"), "风格",
                java.util.List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, java.util.List.of("边界"));
        configJson = JsonCodec.write(config);

        persona = mock(PersonaEntity.class);
        when(persona.getId()).thenReturn(1L);
        when(versionRepository.maxVersionNumber(1L)).thenReturn(2);
        when(versionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createsActiveVersionWhenContentDiffers() {
        when(versionRepository.findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(1L, "ACTIVE"))
                .thenReturn(Optional.empty());

        service.recordActiveFromConfig(persona, configJson, "manual edit via PUT");

        verify(versionRepository).save(any());
        verify(sectionRepository, org.mockito.Mockito.atLeastOnce()).save(any());
    }

    @Test
    void skipsWhenContentUnchanged() {
        PersonaDefinitionVersionEntity current = PersonaDefinitionVersionEntity.create(
                "v1", 1L, 1, "JSON", configJson, "{}", CharacterDefinitionService.sha256(configJson), null);
        current.activate();
        when(versionRepository.findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(1L, "ACTIVE"))
                .thenReturn(Optional.of(current));

        service.recordActiveFromConfig(persona, configJson, "noop");

        verify(versionRepository, never()).save(any());
        assertThat(current.getStatus()).isEqualTo("ACTIVE");
    }
}
