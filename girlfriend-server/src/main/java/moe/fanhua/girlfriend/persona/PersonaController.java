package moe.fanhua.girlfriend.persona;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/personas")
public class PersonaController {

    private final PersonaService personaService;

    public PersonaController(PersonaService personaService) {
        this.personaService = personaService;
    }

    @GetMapping("/active")
    public ApiResponse<PersonaView> active() {
        return ApiResponse.ok(personaService.active());
    }

    @GetMapping
    public ApiResponse<java.util.List<PersonaView>> list() {
        return ApiResponse.ok(personaService.list());
    }

    @PostMapping("/{publicId}/activate")
    public ApiResponse<PersonaView> activate(@PathVariable String publicId) {
        return ApiResponse.ok(personaService.switchActive(publicId));
    }

    @GetMapping("/{publicId}")
    public ApiResponse<PersonaView> get(@PathVariable String publicId) {
        return ApiResponse.ok(personaService.get(publicId));
    }

    @PutMapping("/{publicId}")
    public ApiResponse<PersonaView> update(@PathVariable String publicId,
                                           @RequestBody PersonaConfig config) {
        return ApiResponse.ok(personaService.update(publicId, config, "api update"));
    }

    @GetMapping("/{publicId}/versions")
    public ApiResponse<List<Integer>> versions(@PathVariable String publicId) {
        return ApiResponse.ok(personaService.versions(publicId));
    }

    @PostMapping("/{publicId}/rollback/{version}")
    public ApiResponse<PersonaView> rollback(@PathVariable String publicId, @PathVariable int version) {
        return ApiResponse.ok(personaService.rollback(publicId, version));
    }
}
