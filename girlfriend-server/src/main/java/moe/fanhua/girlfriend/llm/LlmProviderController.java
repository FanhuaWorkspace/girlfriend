package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/llm/providers")
public class LlmProviderController {

    private final LlmProviderService providerService;

    public LlmProviderController(LlmProviderService providerService) {
        this.providerService = providerService;
    }

    public record CreateRequest(String name, String baseUrl, String model, String apiKey) {
    }

    public record UpdateRequest(String baseUrl, String model, String apiKey, Boolean enabled) {
    }

    @GetMapping
    public ApiResponse<List<LlmProviderView>> list() {
        return ApiResponse.ok(providerService.list());
    }

    @GetMapping("/{publicId}")
    public ApiResponse<LlmProviderView> get(@PathVariable String publicId) {
        return ApiResponse.ok(providerService.get(publicId));
    }

    @PostMapping
    public ApiResponse<LlmProviderView> create(@RequestBody CreateRequest request) {
        return ApiResponse.ok(providerService.create(
                request.name(), request.baseUrl(), request.model(), request.apiKey()));
    }

    @PutMapping("/{publicId}")
    public ApiResponse<LlmProviderView> update(@PathVariable String publicId,
                                               @RequestBody UpdateRequest request) {
        return ApiResponse.ok(providerService.update(
                publicId, request.baseUrl(), request.model(), request.apiKey(), request.enabled()));
    }

    @DeleteMapping("/{publicId}")
    public ApiResponse<Void> delete(@PathVariable String publicId) {
        providerService.delete(publicId);
        return ApiResponse.ok(null);
    }
}
