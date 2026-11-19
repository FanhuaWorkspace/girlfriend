package moe.fanhua.girlfriend.persona.definition;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 角色定义接收接口。全部位于管理端鉴权范围内（/api/v1/**）。
 */
@RestController
@RequestMapping("/api/v1/personas/{personaPublicId}/definitions")
public class CharacterDefinitionController {

    private final CharacterDefinitionService service;
    private final moe.fanhua.girlfriend.llm.PromptBuilder promptBuilder;

    public CharacterDefinitionController(CharacterDefinitionService service,
                                          moe.fanhua.girlfriend.llm.PromptBuilder promptBuilder) {
        this.service = service;
        this.promptBuilder = promptBuilder;
    }

    /** 预览：当前生效定义会被注入到 Prompt 的内容（不发起模型调用）。 */
    @GetMapping("/prompt-preview")
    public ApiResponse<java.util.Map<String, Object>> promptPreview(@PathVariable String personaPublicId) {
        String block = promptBuilder.definitionBlock(personaPublicId);
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("injected", block != null);
        data.put("chars", block == null ? 0 : block.length());
        data.put("block", block);
        return ApiResponse.ok(data);
    }

    public record ImportRequest(String format, String content, String note) {
    }

    @PostMapping("/import")
    public ApiResponse<CharacterDefinitionService.ImportResult> importContent(
            @PathVariable String personaPublicId, @RequestBody ImportRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少请求体");
        }
        DefinitionFormat format = parseFormat(request.format(), null);
        return ApiResponse.ok(service.importDefinition(personaPublicId, format, request.content(), request.note()));
    }

    /** 文件上传：format 可省略，按扩展名推断。 */
    @PostMapping(value = "/import/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CharacterDefinitionService.ImportResult> upload(
            @PathVariable String personaPublicId,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) String note) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "文件为空");
        }
        String content = new String(file.getBytes(), StandardCharsets.UTF_8);
        DefinitionFormat parsedFormat = parseFormat(format, file.getOriginalFilename());
        return ApiResponse.ok(service.importDefinition(personaPublicId, parsedFormat, content, note));
    }

    @PostMapping("/validate")
    public ApiResponse<CharacterDefinitionService.ValidationResult> validate(@RequestBody ImportRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少请求体");
        }
        DefinitionFormat format = parseFormat(request.format(), null);
        return ApiResponse.ok(service.validateOnly(format, request.content()));
    }

    @GetMapping
    public ApiResponse<List<CharacterDefinitionService.VersionSummary>> list(@PathVariable String personaPublicId) {
        return ApiResponse.ok(service.listVersions(personaPublicId));
    }

    @GetMapping("/current")
    public ApiResponse<CharacterDefinitionService.VersionDetail> current(@PathVariable String personaPublicId) {
        return ApiResponse.ok(service.current(personaPublicId));
    }

    @GetMapping("/{versionPublicId}")
    public ApiResponse<CharacterDefinitionService.VersionDetail> detail(@PathVariable String personaPublicId,
                                                                       @PathVariable String versionPublicId) {
        return ApiResponse.ok(service.detail(personaPublicId, versionPublicId));
    }

    @PostMapping("/{versionPublicId}/activate")
    public ApiResponse<CharacterDefinitionService.VersionDetail> activate(@PathVariable String personaPublicId,
                                                                        @PathVariable String versionPublicId) {
        return ApiResponse.ok(service.activate(personaPublicId, versionPublicId));
    }

    private DefinitionFormat parseFormat(String explicit, String filename) {
        if (explicit != null && !explicit.isBlank()) {
            try {
                return DefinitionFormat.fromString(explicit);
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, ex.getMessage());
            }
        }
        if (filename != null && !filename.isBlank()) {
            try {
                return DefinitionFormat.fromFilename(filename);
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, ex.getMessage());
            }
        }
        throw new BusinessException(ErrorCode.VALIDATION_FAILED, "必须指定 format（MARKDOWN/JSON/YAML）");
    }
}
