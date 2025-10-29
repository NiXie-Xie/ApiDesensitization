package com.hdu.apisensitivities.controller;

import com.hdu.apisensitivities.entity.DesensitizationRequest;
import com.hdu.apisensitivities.entity.DesensitizationResponse;
import com.hdu.apisensitivities.service.DesensitizationManager;
import com.hdu.apisensitivities.service.SensitiveDetectionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/desensitize")
public class DesensitizationController {

    private final DesensitizationManager desensitizationManager;
    private final SensitiveDetectionService detectionService;

    @Autowired
    public DesensitizationController(DesensitizationManager desensitizationManager,
                                     SensitiveDetectionService detectionService) {
        this.desensitizationManager = desensitizationManager;
        this.detectionService = detectionService;
    }

    @PostMapping("/text")
    public ResponseEntity<DesensitizationResponse> desensitizeText(
            @RequestBody DesensitizationRequest request) {
        DesensitizationResponse response = desensitizationManager.process(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/batch")
    public ResponseEntity<Map<String, DesensitizationResponse>> batchDesensitize(
            @RequestBody List<DesensitizationRequest> requests) {
        Map<String, DesensitizationResponse> responses = requests.parallelStream()
                .collect(java.util.stream.Collectors.toMap(
                        DesensitizationRequest::getContent,
                        desensitizationManager::process
                ));
        return ResponseEntity.ok(responses);
    }

    @PostMapping("/custom-pattern")
    public ResponseEntity<String> addCustomPattern(
            @RequestParam String patternName,
            @RequestParam String regex) {
        detectionService.addCustomPattern(patternName, regex);
        return ResponseEntity.ok("自定义模式添加成功");
    }

    @GetMapping("/health")
    public ResponseEntity<String> healthCheck() {
        return ResponseEntity.ok("Service is healthy");
    }
}
