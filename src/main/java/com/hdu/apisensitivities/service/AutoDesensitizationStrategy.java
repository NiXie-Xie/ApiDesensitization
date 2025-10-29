package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.DesensitizationLevel;
import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 自动脱敏策略
 * 根据敏感信息类型、上下文和重要性自动选择最佳脱敏方式
 */
@Slf4j
@Service
public class AutoDesensitizationStrategy implements DesensitizationStrategy {

    private final Map<SensitiveType, DesensitizationLevel> DEFAULT_LEVELS = Map.of(
            SensitiveType.ID_CARD, DesensitizationLevel.PARTIAL,
            SensitiveType.PHONE_NUMBER, DesensitizationLevel.PARTIAL,
            SensitiveType.EMAIL, DesensitizationLevel.PARTIAL,
            SensitiveType.BANK_CARD, DesensitizationLevel.PARTIAL,
            SensitiveType.API_KEY, DesensitizationLevel.MASKED,
            SensitiveType.CUSTOM, DesensitizationLevel.MASKED
    );

    @Override
    public String desensitize(String text, List<SensitiveEntity> sensitiveEntities) {
        if (sensitiveEntities.isEmpty() || text == null) {
            return text;
        }

        String result = text;
        int textLength = text.length();

        // 对实体进行验证并按重要性排序，从后向前处理
        List<SensitiveEntity> validEntities = sensitiveEntities.stream()
                .filter(entity -> {
                    boolean isValid = entity.getStart() >= 0 && 
                                      entity.getEnd() <= textLength && 
                                      entity.getStart() < entity.getEnd();
                    if (!isValid) {
                        log.warn("检测到无效的敏感实体索引: start={}, end={}, contentLength={}",
                                entity.getStart(), entity.getEnd(), textLength);
                    }
                    return isValid;
                })
                .sorted((e1, e2) -> {
                    // 首先按起始位置从后向前排序
                    int positionCompare = Integer.compare(e2.getStart(), e1.getStart());
                    // 如果位置相同，按重要性排序
                    if (positionCompare == 0) {
                        return compareEntityImportance(e1, e2);
                    }
                    return positionCompare;
                })
                .collect(Collectors.toList());

        // 为每个实体选择最佳的脱敏策略和级别
        for (SensitiveEntity entity : validEntities) {
            try {
                // 选择最佳脱敏级别
                DesensitizationLevel bestLevel = determineBestLevel(entity, text);
                
                // 直接应用脱敏处理，使用当前类实现的方法
                result = applyDesensitization(result, entity, bestLevel);
            } catch (Exception e) {
                log.error("自动脱敏处理单个实体时出错: type={}, start={}, end={}",
                        entity.getType(), entity.getStart(), entity.getEnd(), e);
                // 继续处理其他实体
            }
        }

        return result;
    }

    @Override
    public String desensitizeSingle(String text, SensitiveEntity entity) {
        if (text == null || entity == null || !supportedTypes().contains(entity.getType())) {
            return text;
        }

        try {
            DesensitizationLevel level = determineBestLevel(entity, text);
            return applyDesensitization(text, entity, level);
        } catch (Exception e) {
            log.error("自动脱敏处理单个实体时出错: {}", e.getMessage());
            return text;
        }
    }
    
    @Override
    public String desensitizeSingle(String text, SensitiveEntity entity, DesensitizationLevel level) {
        if (text == null || entity == null || level == null || !supportedTypes().contains(entity.getType())) {
            return text;
        }
        
        try {
            // 如果传入了级别，直接使用该级别
            return applyDesensitization(text, entity, level);
        } catch (Exception e) {
            log.error("自动脱敏处理单个实体时出错: {}", e.getMessage());
            return text;
        }
    }

    /**
     * 确定最佳脱敏级别
     */
    private DesensitizationLevel determineBestLevel(SensitiveEntity entity, String context) {
        // 基础级别
        DesensitizationLevel defaultLevel = DEFAULT_LEVELS.getOrDefault(entity.getType(), DesensitizationLevel.PARTIAL);
        
        // 基于置信度调整
        if (entity.getConfidence() > 0.85) {
            // 高置信度时使用更严格的脱敏
            if (defaultLevel == DesensitizationLevel.PARTIAL && isHighSensitivityType(entity.getType())) {
                return DesensitizationLevel.MASKED;
            }
        } else if (entity.getConfidence() < 0.5) {
            // 低置信度时使用部分脱敏，保留更多信息便于人工审核
            return DesensitizationLevel.PARTIAL;
        }
        
        // 基于上下文调整
        if (isInFormalContext(entity, context)) {
            // 正式文档中可能需要更严格的脱敏
            if (defaultLevel == DesensitizationLevel.PARTIAL) {
                return DesensitizationLevel.MASKED;
            }
        }
        
        return defaultLevel;
    }

    /**
     * 直接对文本应用脱敏，根据级别选择不同的脱敏方式
     */
    private String applyDesensitization(String text, SensitiveEntity entity, DesensitizationLevel level) {
        try {
            // 处理AUTO级别：需要先确定最佳级别
            if (level == DesensitizationLevel.AUTO) {
                DesensitizationLevel bestLevel = determineBestLevel(entity, text);
                return applyDesensitization(text, entity, bestLevel);
            } else if (level == DesensitizationLevel.MASKED) {
                // 完全掩码处理
                String typeName = entity.getType().name();
                return text.substring(0, entity.getStart()) + "[" + typeName + "]" + 
                       text.substring(entity.getEnd());
            } else if (level == DesensitizationLevel.PARTIAL) {
                // 部分脱敏处理
                String content = text.substring(entity.getStart(), entity.getEnd());
                String maskedContent = maskPartial(entity.getType(), content);
                return text.substring(0, entity.getStart()) + maskedContent + 
                       text.substring(entity.getEnd());
            }
            return text;
        } catch (Exception e) {
            log.error("脱敏处理失败: {}, entity={}", e.getMessage(), entity);
            return text;
        }
    }
    
    /**
     * 部分脱敏处理
     */
    private String maskPartial(SensitiveType type, String content) {
        switch (type) {
            case PHONE_NUMBER:
                // 手机号：保留前3后4
                if (content.length() >= 7) {
                    return content.substring(0, 3) + "****" + content.substring(content.length() - 4);
                }
                break;
            case ID_CARD:
                // 身份证：保留前6后4
                if (content.length() >= 10) {
                    return content.substring(0, 6) + "********" + content.substring(content.length() - 4);
                }
                break;
            case EMAIL:
                // 邮箱：保留用户名前2位和域名
                int atIndex = content.indexOf('@');
                if (atIndex > 2) {
                    String username = content.substring(0, atIndex);
                    String domain = content.substring(atIndex);
                    return username.substring(0, 2) + "****" + domain;
                }
                break;
            case BANK_CARD:
                // 银行卡：保留前4后4
                if (content.length() >= 8) {
                    return content.substring(0, 4) + "********" + content.substring(content.length() - 4);
                }
                break;
            case API_KEY:
                // API密钥：保留前8位
                if (content.length() > 8) {
                    return content.substring(0, 8) + "********";
                }
                break;
        }
        // 默认处理：保留前半部分
        if (content.length() > 2) {
            int keepLength = Math.min(content.length() / 2, 4);
            StringBuilder sb = new StringBuilder(content.substring(0, keepLength));
            for (int i = 0; i < content.length() - keepLength; i++) {
                sb.append('*');
            }
            return sb.toString();
        }
        return "**";
    }

    /**
     * 比较实体重要性
     */
    private int compareEntityImportance(SensitiveEntity e1, SensitiveEntity e2) {
        // 基于类型的重要性比较
        Map<SensitiveType, Integer> importanceMap = Map.of(
                SensitiveType.API_KEY, 10,
                SensitiveType.BANK_CARD, 9,
                SensitiveType.ID_CARD, 8,
                SensitiveType.PHONE_NUMBER, 7,
                SensitiveType.EMAIL, 6,
                SensitiveType.CUSTOM, 5
        );
        
        int imp1 = importanceMap.getOrDefault(e1.getType(), 0);
        int imp2 = importanceMap.getOrDefault(e2.getType(), 0);
        
        // 重要性高的优先处理
        return Integer.compare(imp2, imp1);
    }

    /**
     * 检查是否是高敏感度类型
     */
    private boolean isHighSensitivityType(SensitiveType type) {
        return type == SensitiveType.API_KEY || 
               type == SensitiveType.BANK_CARD || 
               type == SensitiveType.ID_CARD;
    }

    /**
     * 检查实体是否在正式上下文中
     */
    private boolean isInFormalContext(SensitiveEntity entity, String text) {
        // 简单的上下文检测：查找周围是否有正式文档标记词
        int contextStart = Math.max(0, entity.getStart() - 50);
        int contextEnd = Math.min(text.length(), entity.getEnd() + 50);
        
        String context = text.substring(contextStart, contextEnd).toLowerCase();
        String[] formalIndicators = {"报告", "文档", "正式", "公开", "公告", "声明"};
        
        for (String indicator : formalIndicators) {
            if (context.contains(indicator)) {
                return true;
            }
        }
        
        return false;
    }

    @Override
    public Set<SensitiveType> supportedTypes() {
        // 自动策略支持所有类型，通过委托给其他策略处理
        return DEFAULT_LEVELS.keySet();
    }
}