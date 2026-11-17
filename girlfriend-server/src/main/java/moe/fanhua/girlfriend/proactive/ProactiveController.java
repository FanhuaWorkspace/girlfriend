package moe.fanhua.girlfriend.proactive;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks")
public class ProactiveController {

    private final ProactiveService service;

    public ProactiveController(ProactiveService service) {
        this.service = service;
    }

    public record CreateRequest(String type, String cronExpr, Instant runAt, String timezone,
                                String messageTemplate, String generationMode, String aiPrompt) {
    }

    public record UpdateRequest(String cronExpr, String messageTemplate,
                                String generationMode, String aiPrompt, Boolean paused) {
    }

    @GetMapping
    public ApiResponse<List<TaskView>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    public ApiResponse<TaskView> create(@RequestBody CreateRequest request) {
        return ApiResponse.ok(service.create(request.type(), request.cronExpr(), request.runAt(),
                request.timezone(), request.messageTemplate(), request.generationMode(), request.aiPrompt()));
    }

    @PutMapping("/{publicId}")
    public ApiResponse<TaskView> update(@PathVariable String publicId, @RequestBody UpdateRequest request) {
        return ApiResponse.ok(service.update(publicId, request.cronExpr(), request.messageTemplate(),
                request.generationMode(), request.aiPrompt(), request.paused()));
    }

    @PostMapping("/{publicId}/pause")
    public ApiResponse<TaskView> pause(@PathVariable String publicId) {
        return ApiResponse.ok(service.pause(publicId));
    }

    @PostMapping("/{publicId}/resume")
    public ApiResponse<TaskView> resume(@PathVariable String publicId) {
        return ApiResponse.ok(service.resume(publicId));
    }

    @DeleteMapping("/{publicId}")
    public ApiResponse<Void> delete(@PathVariable String publicId) {
        service.delete(publicId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/{publicId}/logs")
    public ApiResponse<List<ProactiveService.LogView>> logs(@PathVariable String publicId) {
        return ApiResponse.ok(service.logs(publicId));
    }

    @GetMapping("/global-paused")
    public ApiResponse<Boolean> globalPaused() {
        return ApiResponse.ok(service.globalPaused());
    }

    @PostMapping("/global-pause")
    public ApiResponse<Boolean> globalPause() {
        service.setGlobalPaused(true);
        return ApiResponse.ok(true);
    }

    @PostMapping("/global-resume")
    public ApiResponse<Boolean> globalResume() {
        service.setGlobalPaused(false);
        return ApiResponse.ok(false);
    }
}
