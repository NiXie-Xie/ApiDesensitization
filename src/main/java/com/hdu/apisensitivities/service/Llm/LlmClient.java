package com.hdu.apisensitivities.service.Llm;

import com.hdu.apisensitivities.config.LlmConfig;
import com.hdu.apisensitivities.entity.LlmProvider;

import java.util.Map;

public interface LlmClient {

    //发送请求到LLM API
    String sendRequest(String prompt, LlmConfig config, Map<String, Object> parameters);

    //支持的提供商
    LlmProvider getSupportedProvider();

    //验证配置是否有效
    boolean validateConfig(LlmConfig config);
}
