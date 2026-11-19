package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * 导入前校验：空内容、超限、编码、格式、可解析性。
 */
@Component
public class DefinitionValidator {

    private final DefinitionParserRegistry registry;
    private final int maxBytes;

    public DefinitionValidator(DefinitionParserRegistry registry,
                               @Value("${app.character.max-bytes:1048576}") int maxBytes) {
        this.registry = registry;
        this.maxBytes = maxBytes;
    }

    /** @return 解析结果（校验通过时顺手返回，避免重复解析） */
    public DefinitionSections.Parsed validate(String rawContent, DefinitionFormat format) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "角色定义内容为空");
        }
        int bytes = rawContent.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > maxBytes) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "角色定义过大：" + bytes + " 字节，上限 " + maxBytes);
        }
        if (format == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少格式");
        }
        try {
            DefinitionSections.Parsed parsed = registry.parse(format, rawContent);
            if (parsed.sections().isEmpty()) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "未能从内容中解析出任何章节");
            }
            return parsed;
        } catch (BusinessException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, ex.getMessage());
        }
    }
}
