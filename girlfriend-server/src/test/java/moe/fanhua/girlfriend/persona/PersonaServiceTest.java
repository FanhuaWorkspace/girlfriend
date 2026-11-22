package moe.fanhua.girlfriend.persona;

import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.definition.DefinitionSyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PersonaServiceTest {

    private PersonaRepository repository;
    private PersonaService service;

    private String configJson(String name) {
        return JsonCodec.write(new PersonaConfig(name, "背景", List.of("a", "b", "c"), "风格",
                List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("边界")));
    }

    @BeforeEach
    void setUp() {
        repository = mock(PersonaRepository.class);
        service = new PersonaService(repository, mock(PersonaVersionRepository.class),
                mock(DefinitionSyncService.class));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void switchActiveDisablesOthersAndEnablesTarget() {
        PersonaEntity current = PersonaEntity.create("p-old", "小满", configJson("小满"), true);
        PersonaEntity target = PersonaEntity.create("p-new", "陈思宁", configJson("陈思宁"), false);
        when(repository.findByPublicIdForUpdate("p-new")).thenReturn(Optional.of(target));
        when(repository.findByEnabledTrueOrderByIdAsc()).thenReturn(List.of(current));

        PersonaView view = service.switchActive("p-new");

        assertThat(view.publicId()).isEqualTo("p-new");
        assertThat(view.enabled()).isTrue();
        assertThat(current.isEnabled()).isFalse();
        verify(repository).save(current);
        verify(repository).save(target);
    }

    @Test
    void switchActiveIsNoopWhenAlreadyActive() {
        PersonaEntity target = PersonaEntity.create("p-new", "陈思宁", configJson("陈思宁"), true);
        when(repository.findByPublicIdForUpdate("p-new")).thenReturn(Optional.of(target));

        PersonaView view = service.switchActive("p-new");

        assertThat(view.enabled()).isTrue();
        assertThat(view.name()).isEqualTo("陈思宁");
    }

    @Test
    void switchActiveRejectsUnknownPersona() {
        when(repository.findByPublicIdForUpdate("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.switchActive("missing"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("角色不存在");
    }
}
