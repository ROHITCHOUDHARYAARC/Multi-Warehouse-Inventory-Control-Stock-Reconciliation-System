package com.rohit.inventory.controller;
import com.rohit.inventory.dto.response.ApiResponse; import com.rohit.inventory.dto.response.HealthResponse;
import org.springframework.beans.factory.annotation.Value; import org.springframework.web.bind.annotation.GetMapping; import org.springframework.web.bind.annotation.RequestMapping; import org.springframework.web.bind.annotation.RestController;
@RestController @RequestMapping("/api/v1/health")
public class HealthController {
    private final String instanceId;
    public HealthController(@Value("${eureka.instance.instance-id:local}") String instanceId) { this.instanceId = instanceId; }
    @GetMapping public ApiResponse<HealthResponse> health() { return ApiResponse.success("Backend is operational", new HealthResponse("UP", "inventory-command-center", instanceId)); }
}
