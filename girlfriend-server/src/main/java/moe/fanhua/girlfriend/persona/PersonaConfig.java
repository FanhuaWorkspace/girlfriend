package moe.fanhua.girlfriend.persona;

import java.util.List;

/**
 * 人格配置。序列化后存放在 personas.config（JSON）。
 */
public record PersonaConfig(
        String name,
        String background,
        List<String> traits,
        String languageStyle,
        List<String> catchphrases,
        ReplyLength replyLength,
        EmojiLevel emojiLevel,
        Proactiveness proactiveness,
        List<String> boundaries) {

    public enum ReplyLength {SHORT, MEDIUM, LONG}

    public enum EmojiLevel {NONE, LOW, MEDIUM, HIGH}

    public enum Proactiveness {PASSIVE, NORMAL, ACTIVE}

    /** 校验规则见 SRS §5.3。返回错误列表，空表示通过。 */
    public List<String> validate() {
        List<String> errors = new java.util.ArrayList<>();
        if (name == null || name.isBlank() || name.length() > 32) {
            errors.add("name 必填且不超过 32 字");
        }
        if (background == null || background.isBlank() || background.length() > 2000) {
            errors.add("background 必填且不超过 2000 字");
        }
        if (traits == null || traits.size() < 3 || traits.size() > 8) {
            errors.add("traits 需要 3-8 项");
        }
        if (languageStyle == null || languageStyle.isBlank() || languageStyle.length() > 500) {
            errors.add("languageStyle 必填且不超过 500 字");
        }
        if (catchphrases != null && catchphrases.size() > 10) {
            errors.add("catchphrases 最多 10 项");
        }
        if (boundaries == null || boundaries.isEmpty()) {
            errors.add("boundaries 至少 1 项");
        }
        if (replyLength == null || emojiLevel == null || proactiveness == null) {
            errors.add("replyLength/emojiLevel/proactiveness 必填");
        }
        return errors;
    }

    public boolean isValid() {
        return validate().isEmpty();
    }
}
