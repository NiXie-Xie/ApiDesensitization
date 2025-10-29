package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.DesensitizationLevel;
import com.hdu.apisensitivities.entity.DesensitizationRequest;
import com.hdu.apisensitivities.entity.DesensitizationResponse;
import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DesensitizationManager {

    private final SensitiveDetectionService detectionService;
    private final List<DesensitizationStrategy> strategies;
    private final Set<String> blacklist;
    private final Set<String> whitelist;
    
    @Autowired
    private AutoDesensitizationStrategy autoStrategy;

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
            // 处理前端传入的字符串类型defaultLevel参数
            // 直接使用getter方法获取defaultLevelStr
            if (request.getDefaultLevel() == null && request.getDefaultLevelStr() != null) {
                try {
                    request.setDefaultLevel(DesensitizationLevel.valueOf(request.getDefaultLevelStr()));
                } catch (IllegalArgumentException e) {
                    log.debug("Invalid defaultLevelStr: {}", request.getDefaultLevelStr());
                    // 如果字符串无效，使用默认值PARTIAL
                    request.setDefaultLevel(DesensitizationLevel.PARTIAL);
                }
            }
            
            // 检测敏感信息
            List<SensitiveEntity> entities = detectionService.detectSensitiveInfo(
                    request.getContent(), request.getLanguage());

            // 过滤实体
            entities = filterEntities(entities, request);

            // 应用脱敏处理，支持多级脱敏
            String desensitizedContent = applyLevelBasedDesensitization(request, entities);

            return new DesensitizationResponse(
                    request.getContent(),
                    desensitizedContent,
                    entities,
                    true,
                    "脱敏处理成功"
            );

        } catch (Exception e) {
            log.error("脱敏处理失败", e);
            return new DesensitizationResponse(
                    request.getContent(),
                    request.getContent(),
                    Collections.emptyList(),
                    false,
                    "脱敏处理失败: " + e.getMessage()
            );
        }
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

    /**
     * 基于脱敏级别的脱敏处理
     * 根据请求中的默认级别和特定类型的级别配置来处理敏感信息
     */
    private String applyLevelBasedDesensitization(DesensitizationRequest request, List<SensitiveEntity> entities) {
        if (entities.isEmpty()) {
            return request.getContent();
        }

        // 获取默认脱敏级别，默认使用部分脱敏
        DesensitizationLevel defaultLevel = request.getDefaultLevel() != null ? 
                request.getDefaultLevel() : DesensitizationLevel.PARTIAL;

        // 复制原始内容以避免修改原始数据
        String result = request.getContent();
        int originalLength = result.length();
        
        // 对所有实体进行验证并排序（从后向前处理，避免索引偏移问题）
        List<SensitiveEntity> validEntities = entities.stream()
                .filter(entity -> {
                    // 验证实体索引的有效性
                    boolean isValid = entity.getStart() >= 0 && 
                                      entity.getEnd() <= originalLength && 
                                      entity.getStart() < entity.getEnd();
                    if (!isValid) {
                        log.warn("检测到无效的敏感实体索引: start={}, end={}, contentLength={}", 
                                entity.getStart(), entity.getEnd(), originalLength);
                    }
                    return isValid;
                })
                .sorted((e1, e2) -> Integer.compare(e2.getStart(), e1.getStart())) // 从后向前排序
                .collect(Collectors.toList());
        
        // 为每个有效实体应用脱敏处理
        for (SensitiveEntity entity : validEntities) {
            // 获取该实体类型的脱敏级别
            DesensitizationLevel level = request.getTypeLevelMap().getOrDefault(entity.getType(), defaultLevel);
            
            // 如果是NONE级别，跳过
            if (level == DesensitizationLevel.NONE) {
                continue;
            }
            
            // 选择合适的策略
            DesensitizationStrategy strategy = null;
            // 首先检查是否指定了AUTO级别
            if (level == DesensitizationLevel.AUTO && autoStrategy != null && autoStrategy.supportedTypes().contains(entity.getType())) {
                strategy = autoStrategy;
            } else {
                strategy = selectStrategyForType(entity.getType());
            }
            
            try {
                // 对于大型文本，单独处理每个实体，避免一次性处理大量数据导致的内存问题
                if (strategy instanceof MaskDesensitizationStrategy) {
                    MaskDesensitizationStrategy maskStrategy = (MaskDesensitizationStrategy) strategy;
                    result = maskStrategy.desensitizeSingle(result, entity, level);
                } else if (strategy instanceof PartialDesensitizationStrategy) {
                    PartialDesensitizationStrategy partialStrategy = (PartialDesensitizationStrategy) strategy;
                    result = partialStrategy.desensitizeSingle(result, entity, level);
                } else if (strategy instanceof AutoDesensitizationStrategy) {
                    // 对于自动策略，传递level参数
                    AutoDesensitizationStrategy autoDesensitizationStrategy = (AutoDesensitizationStrategy) strategy;
                    result = autoDesensitizationStrategy.desensitizeSingle(result, entity, level);
                } else {
                    // 对于其他策略，使用带level参数的脱敏方法单独处理
                    result = strategy.desensitizeSingle(result, entity, level);
                }
            } catch (Exception e) {
                log.error("处理单个敏感实体时出错: type={}, start={}, end={}", 
                        entity.getType(), entity.getStart(), entity.getEnd(), e);
                // 继续处理其他实体，而不是因为一个实体失败而中断整个处理
            }
        }

        return result;
    }

    /**
     * 为特定敏感类型选择合适的脱敏策略
     */
    private DesensitizationStrategy selectStrategyForType(SensitiveType type) {
        // 首先尝试使用autoStrategy
        if (autoStrategy != null && autoStrategy.supportedTypes().contains(type)) {
            return autoStrategy;
        }
        return strategies.stream()
                .filter(s -> s.supportedTypes().contains(type))
                .findFirst()
                .orElse(strategies.get(0)); // 默认使用第一个策略
    }

    /**
     * 选择适合所有实体类型的策略
     */
    private DesensitizationStrategy selectStrategy(List<SensitiveEntity> entities) {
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
}
