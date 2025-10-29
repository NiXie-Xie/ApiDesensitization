package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.DesensitizationLevel;
import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PartialDesensitizationStrategy implements DesensitizationStrategy {

    private static final Map<SensitiveType, String> MASK_MAPPING = Map.of(
            SensitiveType.PHONE_NUMBER, "[PHONE]",
            SensitiveType.EMAIL, "[EMAIL]",
            SensitiveType.BANK_CARD, "[BANK_CARD]"
    );

    @Override
    public String desensitize(String text, List<SensitiveEntity> sensitiveEntities) {
        // 默认使用部分脱敏方式处理
        return processWithLevel(text, sensitiveEntities, DesensitizationLevel.PARTIAL);
    }
    
    @Override
    public String desensitizeSingle(String text, SensitiveEntity entity) {
        // 调用带级别的方法，默认为部分脱敏级别
        return desensitizeSingle(text, entity, DesensitizationLevel.PARTIAL);
    }
    
    @Override
    public String desensitizeSingle(String text, SensitiveEntity entity, DesensitizationLevel level) {
        if (text == null || entity == null || level == null || !supportedTypes().contains(entity.getType())) {
            return text;
        }
        
        // 验证实体索引的有效性
        if (entity.getStart() < 0 || entity.getEnd() > text.length() || entity.getStart() >= entity.getEnd()) {
            return text; // 索引无效，返回原始文本
        }
        
        // 获取替换内容
        String replacement = getReplacementByLevel(entity, level);
        if (replacement == null) {
            return text;
        }
        
        // 执行替换
        try {
            return text.substring(0, entity.getStart()) + replacement + text.substring(entity.getEnd());
        } catch (StringIndexOutOfBoundsException e) {
            // 处理索引越界异常
            return text;
        }
    }

    /**
     * 根据脱敏级别处理敏感信息
     */
    public String processWithLevel(String text, List<SensitiveEntity> sensitiveEntities, DesensitizationLevel level) {
        if (sensitiveEntities.isEmpty()) {
            return text;
        }

        List<SensitiveEntity> sortedEntities = sensitiveEntities.stream()
                .sorted((e1, e2) -> Integer.compare(e2.getStart(), e1.getStart()))
                .collect(Collectors.toList());

        String result = text;
        for (SensitiveEntity entity : sortedEntities) {
            // 根据实体类型和默认级别决定是否脱敏及如何脱敏
            String replacement = getReplacementByLevel(entity, level);
            if (replacement != null) {
                result = result.substring(0, entity.getStart()) +
                        replacement +
                        result.substring(entity.getEnd());
            }
        }

        return result;
    }

    /**
     * 根据脱敏级别获取替换文本
     */
    private String getReplacementByLevel(SensitiveEntity entity, DesensitizationLevel level) {
        switch (level) {
            case MASKED:
                // 完全掩码，使用类型标识替换
                return MASK_MAPPING.getOrDefault(entity.getType(), "[SENSITIVE]");
            case PARTIAL:
                // 部分脱敏，根据类型应用不同的脱敏规则
                return applyPartialMask(entity.getOriginalText(), entity.getType());
            case NONE:
                // 不脱敏，返回null表示不替换
                return null;
            default:
                return applyPartialMask(entity.getOriginalText(), entity.getType());
        }
    }

    private String applyPartialMask(String original, SensitiveType type) {
        switch (type) {
            case PHONE_NUMBER:
                return original.length() > 7 ?
                        original.substring(0, 3) + "****" + original.substring(7) : "****";
            case BANK_CARD:
                return original.length() > 4 ?
                        "****" + original.substring(original.length() - 4) : "****";
            case EMAIL:
                int atIndex = original.indexOf('@');
                return atIndex > 0 ?
                        original.substring(0, 2) + "***" + original.substring(atIndex) : "***@***";
            default:
                // 对于不支持的类型，保留前后各2位
                if (original.length() <= 4) {
                    return "***";
                }
                return original.substring(0, 2) + "***" + original.substring(original.length() - 2);
        }
    }

    @Override
    public Set<SensitiveType> supportedTypes() {
        return Set.of(SensitiveType.PHONE_NUMBER, SensitiveType.BANK_CARD, SensitiveType.EMAIL);
    }
}
