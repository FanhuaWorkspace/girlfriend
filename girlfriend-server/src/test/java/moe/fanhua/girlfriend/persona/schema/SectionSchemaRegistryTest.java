package moe.fanhua.girlfriend.persona.schema;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SectionSchemaRegistryTest {

    private final SectionSchemaRegistry registry = new SectionSchemaRegistry(new CharacterSchemaLoader());

    @Test
    void loadsAllContractSections() {
        assertThat(registry.knownKeys()).containsExactlyInAnyOrder(
                "identity", "personality", "personality_parameters", "background", "interests",
                "appearance", "communication", "social", "values", "autonomy", "consistency", "custom");
        assertThat(registry.schema().version()).isEqualTo(2);
    }

    @Test
    void resolvesBibleStyleHeadings() {
        assertThat(registry.resolveKey("1. Identity｜基本身份")).isEqualTo("identity");
        assertThat(registry.resolveKey("2.2 人格特征")).isEqualTo("personality");
        assertThat(registry.resolveKey("3.4 音乐")).isEqualTo("interests");
        assertThat(registry.resolveKey("4.2 头发")).isEqualTo("appearance");
        assertThat(registry.resolveKey("5.1 表达风格")).isEqualTo("communication");
        assertThat(registry.resolveKey("7. Background & Daily Life｜生活背景")).isEqualTo("background");
        assertThat(registry.resolveKey("8. Autonomy｜自主性")).isEqualTo("autonomy");
        assertThat(registry.resolveKey("9. Character Consistency｜人物一致性")).isEqualTo("consistency");
    }

    @Test
    void unknownHeadingIsNotResolved() {
        assertThat(registry.resolveKey("13. Definition Boundaries｜设定边界")).isNull();
        assertThat(registry.resolveKey("随机标题")).isNull();
    }

    @Test
    void policiesComeFromSchema() {
        assertThat(registry.isCore("identity")).isTrue();
        assertThat(registry.isCore("personality_parameters")).isTrue();
        assertThat(registry.isInjectable("interests")).isTrue();
        assertThat(registry.isInjectable("appearance")).isTrue();
        assertThat(registry.policy("custom:秘密设定"))
                .isEqualTo(CharacterSchema.PromptPolicy.SUPPLEMENT);
    }

    @Test
    void mappingRulesAreDeclared() {
        var identity = registry.byKey("identity").orElseThrow();
        assertThat(identity.maps()).isTrue();
        assertThat(identity.map().target()).isEqualTo(CharacterSchema.MapTarget.NAME);
        assertThat(identity.map().extract()).isEqualTo(CharacterSchema.Extract.NAME_LINE);

        var interests = registry.byKey("interests").orElseThrow();
        assertThat(interests.maps()).isFalse();
        assertThat(interests.prompt()).isEqualTo(CharacterSchema.PromptPolicy.SUPPLEMENT);
    }
}
