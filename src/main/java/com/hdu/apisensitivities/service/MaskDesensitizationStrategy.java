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
public class MaskDesensitizationStrategy implements DesensitizationStrategy {

    private static final Map<SensitiveType, String> MASK_MAPPING = Map.of(
            SensitiveType.PHONE_NUMBER, "[PHONE]",
            SensitiveType.EMAIL, "[EMAIL]",
            SensitiveType.ID_CARD, "[ID_CARD]",
            SensitiveType.BANK_CARD, "[BANK_CARD]",
            SensitiveType.API_KEY, "[API_KEY]",
            SensitiveType.CUSTOM, "[SENSITIVE]"
    );

    @Override
    public String desensitize(String text, List<SensitiveEntity> sensitiveEntities) {
        // 默认使用完全掩码方式处理
        return processWithLevel(text, sensitiveEntities, DesensitizationLevel.MASKED);
    }
    
    @Override
    public String desensitizeSingle(String text, SensitiveEntity entity) {
        // 调用带级别的方法，默认为完全掩码级别
        return desensitizeSingle(text, entity, DesensitizationLevel.MASKED);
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

        // 按起始位置排序，从后往前替换避免位置变化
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
                return MASK_MAPPING.getOrDefault(entity.getType(), "[SENSITIVE]");
            case PARTIAL:
                // 对于部分脱敏，我们可以保留前后各一位
                String original = entity.getOriginalText();
                if (original.length() <= 2) {
                    return MASK_MAPPING.getOrDefault(entity.getType(), "[SENSITIVE]");
                }
                return original.charAt(0) + "****" + original.charAt(original.length() - 1);
            case NONE:
                // 不脱敏，返回null表示不替换
                return null;
            default:
                return MASK_MAPPING.getOrDefault(entity.getType(), "[SENSITIVE]");
        }
    }

    @Override
    public Set<SensitiveType> supportedTypes() {
        return MASK_MAPPING.keySet();
    }
}
