package com.hdu.apisensitivities.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmRequest {
    private String prompt;
    private LlmProvider provider;
    private String model;
    private Map<String, Object> parameters;
    private String sessionId;
    private List<String> blacklist;
    private List<String> whitelist;

    // 如果未指定provider，使用默认配置
    public LlmProvider getProvider() {
        return provider != null ? provider : LlmProvider.OPENAI;
    }

    public static LlmRequest fromApiRequest(ApiRequest apiRequest) {
        return LlmRequest.builder()
                .prompt(apiRequest.getPrompt())
                .provider(LlmProvider.OPENAI) // 默认使用OpenAI
                .model(apiRequest.getModel())
                .parameters(apiRequest.getParameters())
                .sessionId(apiRequest.getSessionId())
                .build();
    }
}
