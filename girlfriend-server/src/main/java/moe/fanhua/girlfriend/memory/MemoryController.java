package moe.fanhua.girlfriend.memory;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/memories")
public class MemoryController {

    private final MemoryService memoryService;
    private final MemoryRetriever memoryRetriever;

    public MemoryController(MemoryService memoryService, MemoryRetriever memoryRetriever) {
        this.memoryService = memoryService;
        this.memoryRetriever = memoryRetriever;
    }

    public record UpdateRequest(String content, Double importance, String type) {
    }

    public record ApproveRequest(String content, Double importance, Boolean confirmSensitive) {
    }

    @GetMapping
    public ApiResponse<List<MemoryView>> list(@RequestParam(required = false) String status) {
        return ApiResponse.ok(memoryService.list(status));
    }

    @GetMapping("/candidates")
    public ApiResponse<List<MemoryView>> candidates() {
        return ApiResponse.ok(memoryService.candidates());
    }

    @GetMapping("/export")
    public ApiResponse<List<MemoryView>> export() {
        return ApiResponse.ok(memoryService.export());
    }

    /** 检索调试：返回某个 query 实际会注入 Prompt 的记忆。 */
    @GetMapping("/search")
    public ApiResponse<List<String>> search(@RequestParam String q) {
        return ApiResponse.ok(memoryRetriever.retrieve(memoryService.currentUserId(), q, 5));
    }

    @GetMapping("/{publicId}")
    public ApiResponse<MemoryView> get(@PathVariable String publicId) {
        return ApiResponse.ok(memoryService.get(publicId));
    }

    @PutMapping("/{publicId}")
    public ApiResponse<MemoryView> update(@PathVariable String publicId, @RequestBody UpdateRequest request) {
        return ApiResponse.ok(memoryService.update(publicId, request.content(), request.importance(), request.type()));
    }

    @PostMapping("/{publicId}/disable")
    public ApiResponse<MemoryView> disable(@PathVariable String publicId) {
        return ApiResponse.ok(memoryService.disable(publicId));
    }

    @PostMapping("/{publicId}/enable")
    public ApiResponse<MemoryView> enable(@PathVariable String publicId) {
        return ApiResponse.ok(memoryService.enable(publicId));
    }

    @DeleteMapping("/{publicId}")
    public ApiResponse<Void> delete(@PathVariable String publicId) {
        memoryService.delete(publicId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/candidates/{publicId}/approve")
    public ApiResponse<MemoryView> approve(@PathVariable String publicId, @RequestBody(required = false) ApproveRequest request) {
        String content = request == null ? null : request.content();
        Double importance = request == null ? null : request.importance();
        boolean confirm = request != null && Boolean.TRUE.equals(request.confirmSensitive());
        return ApiResponse.ok(memoryService.approve(publicId, content, importance, confirm));
    }

    @PostMapping("/candidates/{publicId}/reject")
    public ApiResponse<MemoryView> reject(@PathVariable String publicId) {
        return ApiResponse.ok(memoryService.reject(publicId));
    }
}
