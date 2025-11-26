package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.DesensitizationRequest;
import com.hdu.apisensitivities.entity.DesensitizationResponse;
import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import com.hdu.apisensitivities.service.SensitiveDetection.SensitiveDetectionService;
import com.hdu.apisensitivities.service.Desensitization.DesensitizationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DesensitizationManager {

    private final SensitiveDetectionService detectionService;
    private final List<DesensitizationStrategy> strategies;
    private final Set<String> blacklist;
    private final Set<String> whitelist;

    @Autowired
    public DesensitizationManager(SensitiveDetectionService detectionService,
                                  List<DesensitizationStrategy> strategies) {
        this.detectionService = detectionService;
        this.strategies = strategies;
        this.blacklist = loadBlacklist();
        this.whitelist = loadWhitelist();
    }

    public DesensitizationResponse process(DesensitizationRequest request) {
        try {
            // 根据请求的数据类型执行不同的检测和脱敏逻辑
            List<SensitiveEntity> entities = detectSensitiveEntities(request);
            
            // 过滤实体
            entities = filterEntities(entities, request);
            
            // 执行脱敏
            DesensitizationResult result = applyDesensitization(request, entities);
            
            // 构建响应
            return new DesensitizationResponse(
                    result.getOriginalContent(),
                    result.getDesensitizedContent(),
                    entities,
                    true,
                    "脱敏处理成功"
            );

        } catch (Exception e) {
            log.error("脱敏处理失败", e);
            String originalContent = request.getMainContent() != null ? request.getMainContent() : "";
            return new DesensitizationResponse(
                    originalContent,
                    originalContent,
                    Collections.emptyList(),
                    false,
                    "脱敏处理失败: " + e.getMessage()
            );
        }
    }
    
    private List<SensitiveEntity> detectSensitiveEntities(DesensitizationRequest request) {
        List<SensitiveEntity> entities = new ArrayList<>();
        
        // 根据数据类型选择检测方法
        if (request.isStructuredData()) {
            // 结构化数据检测
            entities = detectionService.detectSensitiveInfoInStructuredData(
                    request.getStructuredData(), request.getLanguage());
        } else if (request.isBinaryData()) {
            // 二进制数据检测
            entities = detectionService.detectSensitiveInfoInBinary(
                    request.getBinaryData(), request.getDataType(), request.getLanguage());
        } else if (request.getContent() != null) {
            // 文本数据检测
            entities = detectionService.detectSensitiveInfo(
                    request.getContent(), request.getLanguage());
        }
        
        log.info("检测完成，类型: {}, 发现 {} 个敏感实体", 
                request.getDataType() != null ? request.getDataType() : "TEXT", 
                entities.size());
        
        return entities;
    }

    private List<SensitiveEntity> filterEntities(List<SensitiveEntity> entities, DesensitizationRequest request) {
        return entities.stream()
                .filter(entity -> !isInBlacklist(entity.getOriginalText(), request))
                .filter(entity -> !isInWhitelist(entity.getOriginalText(), request))
                .collect(Collectors.toList());
    }

    private boolean isInBlacklist(String text, DesensitizationRequest request) {
        Set<String> effectiveBlacklist = new HashSet<>(blacklist);
        if (request.getBlacklist() != null) {
            effectiveBlacklist.addAll(request.getBlacklist());
        }
        return effectiveBlacklist.stream().anyMatch(text::contains);
    }

    private boolean isInWhitelist(String text, DesensitizationRequest request) {
        Set<String> effectiveWhitelist = new HashSet<>(whitelist);
        if (request.getWhitelist() != null) {
            effectiveWhitelist.addAll(request.getWhitelist());
        }
        return effectiveWhitelist.stream().anyMatch(text::contains);
    }

    private DesensitizationResult applyDesensitization(DesensitizationRequest request, List<SensitiveEntity> entities) {
        if (entities.isEmpty()) {
            return new DesensitizationResult(
                    request.getMainContent(), 
                    request.getMainContent());
        }
        
        // 根据数据类型和指定策略选择合适的脱敏策略
        DesensitizationStrategy strategy = selectStrategy(request, entities);
        
        if (request.isStructuredData()) {
            // 结构化数据脱敏
            Map<String, Object> desensitizedData = strategy.desensitizeStructuredData(
                    request.getStructuredData(), entities);
            return new DesensitizationResult(
                    request.getStructuredData().toString(),
                    desensitizedData.toString());
        } else if (request.isBinaryData()) {
            // 二进制数据脱敏
            byte[] desensitizedBinary = strategy.desensitizeBinaryData(
                    request.getBinaryData(), request.getDataType(), entities);
            return new DesensitizationResult(
                    request.getDataType() + " 数据",
                    "脱敏后的 " + request.getDataType() + " 数据");
        } else {
            // 文本数据脱敏
            String desensitizedContent = strategy.desensitize(
                    request.getContent(), entities);
            return new DesensitizationResult(
                    request.getContent(),
                    desensitizedContent);
        }
    }

    private DesensitizationStrategy selectStrategy(DesensitizationRequest request, List<SensitiveEntity> entities) {
        String requestedStrategy = request.getStrategy();
        String dataType = request.getDataType();
        
        // 1. 如果请求指定了策略，优先使用
        if (requestedStrategy != null) {
            Optional<DesensitizationStrategy> strategy = strategies.stream()
                    .filter(s -> s.getName().equals(requestedStrategy) && 
                               (dataType == null || s.supportsDataType(dataType)))
                    .findFirst();
            if (strategy.isPresent()) {
                return strategy.get();
            }
        }
        
        // 2. 根据数据类型选择支持的策略
        if (dataType != null) {
            Optional<DesensitizationStrategy> strategy = strategies.stream()
                    .filter(s -> s.supportsDataType(dataType))
                    .findFirst();
            if (strategy.isPresent()) {
                return strategy.get();
            }
        }
        
        // 3. 回退到基于敏感类型选择策略
        Set<SensitiveType> types = entities.stream()
                .map(SensitiveEntity::getType)
                .collect(Collectors.toSet());

        return strategies.stream()
                .filter(s -> s.supportedTypes().containsAll(types))
                .findFirst()
                .orElse(strategies.get(0)); // 默认使用第一个策略
    }

    private Set<String> loadBlacklist() {
        return Set.of("secret_key", "password", "token", "private_key", "auth_key");
    }

    private Set<String> loadWhitelist() {
        return Set.of("example@example.com", "400-123-4567", "test@test.com");
    }
    
    // 内部类，用于封装脱敏结果
    private static class DesensitizationResult {
        private final String originalContent;
        private final String desensitizedContent;
        
        public DesensitizationResult(String originalContent, String desensitizedContent) {
            this.originalContent = originalContent;
            this.desensitizedContent = desensitizedContent;
        }
        
        public String getOriginalContent() {
            return originalContent;
        }
        
        public String getDesensitizedContent() {
            return desensitizedContent;
        }
    }
}
