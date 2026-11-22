package moe.fanhua.girlfriend.characterpack;

import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaRepository;
import moe.fanhua.girlfriend.persona.definition.CharacterDefinitionService;
import moe.fanhua.girlfriend.persona.definition.DefinitionFormat;
import moe.fanhua.girlfriend.persona.schema.CharacterSchemaLoader;
import moe.fanhua.girlfriend.persona.schema.SectionSchemaRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CharacterPackServiceTest {

    private PersonaRepository personaRepository;
    private CharacterDefinitionService definitionService;
    private CharacterPackService service;

    @BeforeEach
    void setUp() {
        personaRepository = mock(PersonaRepository.class);
        definitionService = mock(CharacterDefinitionService.class);
        service = new CharacterPackService(personaRepository, definitionService,
                new SectionSchemaRegistry(new CharacterSchemaLoader()));
        when(personaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(personaRepository.findFirstByNameOrderByIdAsc(anyString())).thenReturn(Optional.empty());
        when(definitionService.importDefinition(anyString(), eq(DefinitionFormat.MARKDOWN), anyString(), anyString()))
                .thenReturn(new CharacterDefinitionService.ImportResult(summary("v-public", 1, "PENDING"), false));
    }

    private CharacterDefinitionService.VersionSummary summary(String publicId, int version, String status) {
        Instant now = Instant.now();
        return new CharacterDefinitionService.VersionSummary(publicId, version, "MARKDOWN", status,
                "hash", 39, "pack", now, null);
    }

    private String manifest(String extra) {
        return """
                name: 陈思宁
                version: 1.0.0
                schemaVersion: 2
                format: MARKDOWN
                """ + extra;
    }

    @Test
    void createsPersonaAndImportsBible() {
        var result = service.importPack(new CharacterPackService.ImportRequest(manifest(""), "# 身份\n名字：陈思宁"));

        assertThat(result.personaCreated()).isTrue();
        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.versionNumber()).isEqualTo(1);
        verify(personaRepository).save(any());
        verify(definitionService).importDefinition(anyString(), eq(DefinitionFormat.MARKDOWN), anyString(), anyString());
    }

    @Test
    void activatesWhenManifestRequestsIt() {
        when(definitionService.activate(anyString(), eq("v-public")))
                .thenReturn(new CharacterDefinitionService.VersionDetail("v-public", 1, "MARKDOWN", "ACTIVE",
                        "hash", "pack", Instant.now(), Instant.now(), "# raw", List.of()));

        var result = service.importPack(new CharacterPackService.ImportRequest(
                manifest("activate: true\n"), "# 身份\n名字：陈思宁"));

        assertThat(result.status()).isEqualTo("ACTIVE");
        verify(definitionService).activate(anyString(), eq("v-public"));
    }

    @Test
    void rejectsIncompatibleSchemaVersion() {
        String bad = "name: 陈思宁\nschemaVersion: 1\n";

        assertThatThrownBy(() -> service.importPack(new CharacterPackService.ImportRequest(bad, "# 身份")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("schema 版本不兼容");
        verify(personaRepository, never()).save(any());
    }

    @Test
    void rejectsMissingName() {
        String bad = "version: 1.0.0\nschemaVersion: 2\n";

        assertThatThrownBy(() -> service.importPack(new CharacterPackService.ImportRequest(bad, "# 身份")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("name");
    }

    @Test
    void usesExistingPersonaWhenSpecified() {
        PersonaEntity existing = PersonaEntity.create("01JGFEXISTING00000000000", "陈思宁", "{}", true);
        when(personaRepository.findByPublicId("01JGFEXISTING00000000000")).thenReturn(Optional.of(existing));

        var result = service.importPack(new CharacterPackService.ImportRequest(
                manifest("personaPublicId: 01JGFEXISTING00000000000\n"), "# 身份\n名字：陈思宁"));

        assertThat(result.personaCreated()).isFalse();
        assertThat(result.personaPublicId()).isEqualTo("01JGFEXISTING00000000000");
        verify(personaRepository, never()).save(any());
    }
    @Test
    void reusesPersonaWithSameName() {
        PersonaEntity existing = PersonaEntity.create("01JGFREUSE00000000000000", "陈思宁", "{}", false);
        when(personaRepository.findFirstByNameOrderByIdAsc("陈思宁")).thenReturn(Optional.of(existing));

        var result = service.importPack(new CharacterPackService.ImportRequest(manifest(""), "# 身份\n名字：陈思宁"));

        assertThat(result.personaCreated()).isFalse();
        assertThat(result.personaPublicId()).isEqualTo("01JGFREUSE00000000000000");
        verify(personaRepository, never()).save(any());
    }
}