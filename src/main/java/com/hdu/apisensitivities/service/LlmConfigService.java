package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.config.LlmConfig;
import com.hdu.apisensitivities.entity.LlmProvider;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
public class LlmConfigService {

    private final Map<LlmProvider, LlmConfig> configMap = new HashMap<>();

    @Value("${llm.providers.openai.url:https://api.openai.com/v1/chat/completions}")
    private String openaiUrl;

    @Value("${llm.providers.openai.key:}")
    private String openaiKey;

    @Value("${llm.providers.openai.model:gpt-3.5-turbo}")
    private String openaiModel;

    @Value("${llm.providers.deepseek.url:https://api.deepseek.com/v1/chat/completions}")
    private String deepseekUrl;

    @Value("${llm.providers.deepseek.key:}")
    private String deepseekKey;

    @Value("${llm.providers.deepseek.model:deepseek-chat}")
    private String deepseekModel;

    @Value("${llm.providers.doubao.url:https://ark.cn-beijing.volces.com/api/v3/chat/completions}")
    private String doubaoUrl;

    @Value("${llm.providers.doubao.key:}")
    private String doubaoKey;

    @Value("${llm.providers.doubao.model:doubao-pro}")
    private String doubaoModel;

    @Value("${llm.default.temperature:0.7}")
    private Double defaultTemperature;

    @Value("${llm.default.maxTokens:1000}")
    private Integer defaultMaxTokens;

    @PostConstruct
    public void init() {
        // 初始化OpenAI配置
        configMap.put(LlmProvider.OPENAI, LlmConfig.builder()
                .provider(LlmProvider.OPENAI)
                .apiUrl(openaiUrl)
                .apiKey(openaiKey)
                .model(openaiModel)
                .temperature(defaultTemperature)
                .maxTokens(defaultMaxTokens)
                .build());

        // 初始化DeepSeek配置
        configMap.put(LlmProvider.DEEPSEEK, LlmConfig.builder()
                .provider(LlmProvider.DEEPSEEK)
                .apiUrl(deepseekUrl)
                .apiKey(deepseekKey)
                .model(deepseekModel)
                .temperature(defaultTemperature)
                .maxTokens(defaultMaxTokens)
                .build());

        // 初始化豆包配置
        configMap.put(LlmProvider.DOUBAO, LlmConfig.builder()
                .provider(LlmProvider.DOUBAO)
                .apiUrl(doubaoUrl)
                .apiKey(doubaoKey)
                .model(doubaoModel)
                .temperature(defaultTemperature)
                .maxTokens(defaultMaxTokens)
                .build());

        log.info("LLM配置初始化完成，已配置 {} 个提供商", configMap.size());
    }

    public Optional<LlmConfig> getConfig(LlmProvider provider) {
        return Optional.ofNullable(configMap.get(provider));
    }

    public LlmConfig getConfigOrDefault(LlmProvider provider) {
        return configMap.getOrDefault(provider, configMap.get(LlmProvider.OPENAI));
    }

    public void updateConfig(LlmProvider provider, LlmConfig config) {
        configMap.put(provider, config);
        log.info("更新LLM提供商配置: {}", provider);
    }

    public Map<LlmProvider, LlmConfig> getAllConfigs() {
        return new HashMap<>(configMap);
    }

    public boolean isProviderEnabled(LlmProvider provider) {
        LlmConfig config = configMap.get(provider);
        return config != null && config.getApiKey() != null && !config.getApiKey().trim().isEmpty();
    }
}
