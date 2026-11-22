package moe.fanhua.girlfriend.characterpack;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 角色包导入接口。
 */
@RestController
@RequestMapping("/api/v1/character-packs")
public class CharacterPackController {

    private final CharacterPackService service;

    public CharacterPackController(CharacterPackService service) {
        this.service = service;
    }

    @PostMapping("/import")
    public ApiResponse<CharacterPackService.ImportResult> importJson(
            @RequestBody CharacterPackService.ImportRequest request) {
        return ApiResponse.ok(service.importPack(request));
    }

    /** 双文件上传：manifest.yaml + bible.md */
    @PostMapping(value = "/import/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CharacterPackService.ImportResult> upload(
            @RequestPart("manifest") MultipartFile manifest,
            @RequestPart("bible") MultipartFile bible) throws IOException {
        if (manifest == null || manifest.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "manifest 为空");
        }
        if (bible == null || bible.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "bible 为空");
        }
        return ApiResponse.ok(service.importPack(new CharacterPackService.ImportRequest(
                new String(manifest.getBytes(), StandardCharsets.UTF_8),
                new String(bible.getBytes(), StandardCharsets.UTF_8))));
    }
}
