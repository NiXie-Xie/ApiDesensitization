package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.config.LlmConfig;
import com.hdu.apisensitivities.entity.*;
import com.hdu.apisensitivities.service.Llm.LlmClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LlmProxyService {

    private final DesensitizationManager desensitizationManager;
    private final LlmConfigService configService;
    private final Map<LlmProvider, LlmClient> llmClients;

    @Autowired
    public LlmProxyService(DesensitizationManager desensitizationManager,
                           LlmConfigService configService,
                           List<LlmClient> clients) {
        this.desensitizationManager = desensitizationManager;
        this.configService = configService;
        this.llmClients = clients.stream()
                .collect(Collectors.toMap(LlmClient::getSupportedProvider, client -> client));
    }

    //处理LLM请求（新版）

    public LlmResponse processLlmRequest(LlmRequest request) {
        Instant start = Instant.now();

        try {
            LlmProvider provider = request.getProvider();
            LlmConfig config = configService.getConfigOrDefault(provider);

            log.info("开始处理LLM请求，提供商: {}, 会话ID: {}", provider, request.getSessionId());

            // 验证提供商是否启用
            if (!configService.isProviderEnabled(provider)) {
                throw new RuntimeException("LLM提供商未启用或配置不完整: " + provider);
            }

            // 输入脱敏
            DesensitizationRequest inputRequest = buildDesensitizationRequest(request, request.getPrompt());
            DesensitizationResponse inputDesensitized = desensitizationManager.process(inputRequest);

            log.info("输入脱敏完成，检测到 {} 个敏感实体", inputDesensitized.getDetectedEntities().size());

            // 调用LLM API
            String llmResponse = callLlmApi(inputDesensitized.getDesensitizedContent(), config, request.getParameters(), provider);
            log.info("LLM API调用完成，提供商: {}", provider);

            // 输出脱敏
            DesensitizationRequest outputRequest = buildDesensitizationRequest(request, llmResponse);
            DesensitizationResponse outputDesensitized = desensitizationManager.process(outputRequest);

            log.info("输出脱敏完成，检测到 {} 个敏感实体", outputDesensitized.getDetectedEntities().size());

            long processingTime = Duration.between(start, Instant.now()).toMillis();

            return LlmResponse.builder()
                    .originalResponse(llmResponse)
                    .desensitizedResponse(outputDesensitized.getDesensitizedContent())
                    .inputSensitiveEntities(inputDesensitized.getDetectedEntities())
                    .outputSensitiveEntities(outputDesensitized.getDetectedEntities())
                    .provider(provider)
                    .model(config.getModel())
                    .processingTimeMs(processingTime)
                    .success(true)
                    .build();

        } catch (Exception e) {
            log.error("处理LLM请求失败", e);
            long processingTime = Duration.between(start, Instant.now()).toMillis();

            return LlmResponse.builder()
                    .originalResponse(null)
                    .desensitizedResponse(null)
                    .inputSensitiveEntities(List.of())
                    .outputSensitiveEntities(List.of())
                    .provider(request.getProvider())
                    .processingTimeMs(processingTime)
                    .success(false)
                    .errorMessage(e.getMessage())
                    .build();
        }
    }

    //处理LLM请求（兼容旧版ApiRequest）

    public ApiResponse processLlmRequest(ApiRequest request) {
        LlmRequest llmRequest = request.toLlmRequest();
        LlmResponse llmResponse = processLlmRequest(llmRequest);
        return llmResponse.toApiResponse();
    }

    @Async
    public CompletableFuture<LlmResponse> processLlmRequestAsync(LlmRequest request) {
        return CompletableFuture.completedFuture(processLlmRequest(request));
    }

    @Async
    public CompletableFuture<ApiResponse> processLlmRequestAsync(ApiRequest request) {
        return CompletableFuture.completedFuture(processLlmRequest(request));
    }

    //批量处理LLM请求
    public Map<String, LlmResponse> batchProcessLlmRequests(List<LlmRequest> requests) {
        return requests.parallelStream()
                .collect(Collectors.toMap(
                        LlmRequest::getSessionId,
                        this::processLlmRequest
                ));
    }

    public Map<String, ApiResponse> batchProcessLlmRequestsLegacy(List<ApiRequest> requests) {
        return requests.parallelStream()
                .collect(Collectors.toMap(
                        ApiRequest::getSessionId,
                        this::processLlmRequest
                ));
    }

    //测试所有提供商配置

    public Map<LlmProvider, Boolean> testAllProviders() {
        return llmClients.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> {
                            try {
                                LlmConfig config = configService.getConfigOrDefault(entry.getKey());
                                return configService.isProviderEnabled(entry.getKey()) &&
                                        entry.getValue().validateConfig(config);
                            } catch (Exception e) {
                                log.warn("提供商测试失败: {}", entry.getKey(), e);
                                return false;
                            }
                        }
                ));
    }

    private DesensitizationRequest buildDesensitizationRequest(LlmRequest request, String content) {
        return DesensitizationRequest.builder()
                .content(content)
                .language("mixed")
                .strictMode(true)
                .blacklist(request.getBlacklist())
                .whitelist(request.getWhitelist())
                .build();
    }

    private String callLlmApi(String desensitizedPrompt, LlmConfig config,
                              Map<String, Object> parameters, LlmProvider provider) {
        LlmClient client = llmClients.get(provider);
        if (client == null) {
            throw new RuntimeException("不支持的LLM提供商: " + provider);
        }

        return client.sendRequest(desensitizedPrompt, config, parameters);
    }
}
