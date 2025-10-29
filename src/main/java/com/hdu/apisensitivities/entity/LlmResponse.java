package com.hdu.apisensitivities.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmResponse {
    private String originalResponse;
    private String desensitizedResponse;
    private List<SensitiveEntity> inputSensitiveEntities;
    private List<SensitiveEntity> outputSensitiveEntities;
    private LlmProvider provider;
    private String model;
    private Long processingTimeMs;
    private boolean success;
    private String errorMessage;

    public ApiResponse toApiResponse() {
        return ApiResponse.builder()
                .originalResponse(this.originalResponse)
                .desensitizedResponse(this.desensitizedResponse)
                .inputSensitiveEntities(this.inputSensitiveEntities)
                .outputSensitiveEntities(this.outputSensitiveEntities)
                .build();
    }
}
