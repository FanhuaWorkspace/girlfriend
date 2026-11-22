package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaRepository;
import moe.fanhua.girlfriend.persona.PersonaVersionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CharacterDefinitionServiceTest {

    private PersonaRepository personaRepository;
    private PersonaVersionRepository personaVersionRepository;
    private PersonaDefinitionVersionRepository versionRepository;
    private PersonaDefinitionSectionRepository sectionRepository;
    private CharacterDefinitionService service;
    private PersonaEntity persona;

    @BeforeEach
    void setUp() {
        personaRepository = mock(PersonaRepository.class);
        personaVersionRepository = mock(PersonaVersionRepository.class);
        versionRepository = mock(PersonaDefinitionVersionRepository.class);
        sectionRepository = mock(PersonaDefinitionSectionRepository.class);

        PersonaConfig config = new PersonaConfig("小满", "背景", List.of("a", "b", "c"), "风格",
                List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("边界"));
        persona = mock(PersonaEntity.class);
        when(persona.getId()).thenReturn(1L);
        when(persona.getPublicId()).thenReturn("persona-public");
        when(persona.getConfig()).thenReturn(JsonCodec.write(config));
        when(persona.getCurrentVersion()).thenReturn(1);
        when(personaRepository.findByPublicId("persona-public")).thenReturn(Optional.of(persona));
        when(personaRepository.findByPublicIdForUpdate("persona-public")).thenReturn(Optional.of(persona));
        when(personaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        when(versionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(versionRepository.maxVersionNumber(1L)).thenReturn(0);

        var schemaRegistry = new moe.fanhua.girlfriend.persona.schema.SectionSchemaRegistry(
                new moe.fanhua.girlfriend.persona.schema.CharacterSchemaLoader());
        service = new CharacterDefinitionService(personaRepository, personaVersionRepository,
                versionRepository, sectionRepository, new DefinitionValidator(
                new DefinitionParserRegistry(List.of(new MarkdownDefinitionParser(),
                        new JsonDefinitionParser(), new YamlDefinitionParser())), 1048576),
                new moe.fanhua.girlfriend.persona.schema.SectionMapper(schemaRegistry));
    }

    @Test
    void importCreatesPendingVersionWithSections() {
        when(versionRepository.findFirstByPersonaIdAndContentHash(anyLong(), anyString())).thenReturn(Optional.empty());

        CharacterDefinitionService.ImportResult result = service.importDefinition(
                "persona-public", DefinitionFormat.MARKDOWN, "# 身份\n名字：陈思宁", "初次导入");

        assertThat(result.duplicate()).isFalse();
        assertThat(result.version().status()).isEqualTo("PENDING");
        assertThat(result.version().versionNumber()).isEqualTo(1);
        verify(sectionRepository, org.mockito.Mockito.atLeastOnce()).save(any());
    }

    @Test
    void duplicateContentIsDetected() {
        PersonaDefinitionVersionEntity existing = PersonaDefinitionVersionEntity.create(
                "v-public", 1L, 2, "MARKDOWN", "# 身份\n名字：陈思宁", "{}", "hash", null);
        when(versionRepository.findFirstByPersonaIdAndContentHash(anyLong(), anyString()))
                .thenReturn(Optional.of(existing));

        CharacterDefinitionService.ImportResult result = service.importDefinition(
                "persona-public", DefinitionFormat.MARKDOWN, "# 身份\n名字：陈思宁", null);

        assertThat(result.duplicate()).isTrue();
        assertThat(result.version().versionNumber()).isEqualTo(2);
        verify(versionRepository, never()).save(any());
    }

    @Test
    void emptyContentIsRejected() {
        assertThatThrownBy(() -> service.importDefinition("persona-public", DefinitionFormat.MARKDOWN, "   ", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("为空");
    }

    @Test
    void activateAppliesConfigAndArchivesPrevious() {
        PersonaDefinitionVersionEntity target = PersonaDefinitionVersionEntity.create(
                "v-public", 1L, 2, "MARKDOWN", "# 身份\n名字：陈思宁", "{}", "hash", null);
        PersonaDefinitionVersionEntity previous = PersonaDefinitionVersionEntity.create(
                "v-old", 1L, 1, "JSON", "{}", "{}", "oldhash", null);
        previous.activate();

        when(versionRepository.findByPublicId("v-public")).thenReturn(Optional.of(target));
        when(versionRepository.findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(1L, "ACTIVE"))
                .thenReturn(Optional.of(previous));
        when(sectionRepository.findByVersionIdOrderBySectionOrderAsc(any())).thenReturn(List.of(
                PersonaDefinitionSectionEntity.create(0L, "identity", "身份", "名字：陈思宁", 0, true),
                PersonaDefinitionSectionEntity.create(0L, "personality", "人格", "温柔、倔强、爱较真", 1, true),
                PersonaDefinitionSectionEntity.create(0L, "background", "背景", "新背景", 2, true)));

        CharacterDefinitionService.VersionDetail detail = service.activate("persona-public", "v-public");

        assertThat(detail.status()).isEqualTo("ACTIVE");
        assertThat(previous.getStatus()).isEqualTo("ARCHIVED");
        verify(persona).applyConfig(org.mockito.ArgumentMatchers.contains("陈思宁"), anyString());
        verify(personaVersionRepository).save(any());
    }

    @Test
    void activateRejectsIncompleteDefinition() {
        PersonaDefinitionVersionEntity target = PersonaDefinitionVersionEntity.create(
                "v-public", 1L, 2, "MARKDOWN", "# 身份\n名字：陈思宁", "{}", "hash", null);
        when(versionRepository.findByPublicId("v-public")).thenReturn(Optional.of(target));
        // 只给 identity，traits 等仍用旧值（合法），但把旧配置改成空背景 → 校验失败
        when(persona.getConfig()).thenReturn(JsonCodec.write(new PersonaConfig("旧", "", List.of(),
                "风格", List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("边界"))));
        when(sectionRepository.findByVersionIdOrderBySectionOrderAsc(any())).thenReturn(List.of(
                PersonaDefinitionSectionEntity.create(0L, "background", "背景", "", 0, true)));

        assertThatThrownBy(() -> service.activate("persona-public", "v-public"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("无法生效");
    }
    @Test
    void importStoresRawContentVerbatim() {
        when(versionRepository.findFirstByPersonaIdAndContentHash(anyLong(), anyString())).thenReturn(Optional.empty());
        String raw = "# 身份\n名字：小满\n\n- 列表项\n特殊字符：（）——✨ & <tag>\n";

        service.importDefinition("persona-public", DefinitionFormat.MARKDOWN, raw, null);

        org.mockito.ArgumentCaptor<PersonaDefinitionVersionEntity> captor =
                org.mockito.ArgumentCaptor.forClass(PersonaDefinitionVersionEntity.class);
        verify(versionRepository).save(captor.capture());
        assertThat(captor.getValue().getRawContent()).isEqualTo(raw);
        assertThat(captor.getValue().getContentHash()).isEqualTo(CharacterDefinitionService.sha256(raw));
    }

    @Test
    void activatingOlderVersionArchivesNewerOne() {
        PersonaDefinitionVersionEntity older = PersonaDefinitionVersionEntity.create(
                "v-old", 1L, 1, "MARKDOWN", "# 身份\n名字：小满", "{}", "h1", null);
        PersonaDefinitionVersionEntity newer = PersonaDefinitionVersionEntity.create(
                "v-new", 1L, 2, "MARKDOWN", "# 身份\n名字：阿华", "{}", "h2", null);
        newer.activate();

        when(versionRepository.findByPublicId("v-old")).thenReturn(Optional.of(older));
        when(versionRepository.findFirstByPersonaIdAndStatusOrderByVersionNumberDesc(1L, "ACTIVE"))
                .thenReturn(Optional.of(newer));
        when(sectionRepository.findByVersionIdOrderBySectionOrderAsc(any())).thenReturn(List.of(
                PersonaDefinitionSectionEntity.create(0L, "identity", "身份", "名字：小满", 0, true)));

        service.activate("persona-public", "v-old");

        assertThat(older.getStatus()).isEqualTo("ACTIVE");
        assertThat(newer.getStatus()).isEqualTo("ARCHIVED");
    }
}