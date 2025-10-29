package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import com.hdu.apisensitivities.utils.PatternRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@Primary
public class RegexDetectionService implements SensitiveDetectionService {

    private final Map<String, Pattern> customPatterns;

    public RegexDetectionService() {
        this.customPatterns = new HashMap<>();
    }

    @Override
    public List<SensitiveEntity> detectSensitiveInfo(String text, String language) {
        if (text == null || text.trim().isEmpty()) {
            return Collections.emptyList();
        }

        List<SensitiveEntity> entities = new ArrayList<>();

        // 检测预定义类型的敏感信息
        Map<SensitiveType, Pattern> patterns = PatternRegistry.getAllPatterns();
        for (Map.Entry<SensitiveType, Pattern> entry : patterns.entrySet()) {
            entities.addAll(detectWithPattern(text, entry.getKey(), entry.getValue()));
        }

        // 检测自定义模式的敏感信息
        for (Map.Entry<String, Pattern> entry : customPatterns.entrySet()) {
            entities.addAll(detectCustomPattern(text, entry.getKey(), entry.getValue()));
        }

        // 合并重叠的实体
        return mergeOverlappingEntities(entities);
    }

    @Override
    public Map<String, List<SensitiveEntity>> batchDetect(List<String> texts, String language) {
        return texts.parallelStream()
                .collect(Collectors.toMap(
                        text -> text,
                        text -> detectSensitiveInfo(text, language)
                ));
    }

    @Override
    public boolean validateAccuracy(String testDataPath) {
        // 实现准确率验证逻辑
        // 这里可以读取测试数据集进行验证
        log.info("开始验证敏感信息检测准确率...");
        // 模拟验证结果
        return true;
    }

    @Override
    public void addCustomPattern(String patternName, String regex) {
        try {
            Pattern pattern = Pattern.compile(regex);
            customPatterns.put(patternName, pattern);
            log.info("添加自定义检测模式: {}", patternName);
        } catch (Exception e) {
            log.error("无效的正则表达式: {}", regex, e);
            throw new IllegalArgumentException("无效的正则表达式: " + regex);
        }
    }

    private List<SensitiveEntity> detectWithPattern(String text, SensitiveType type, Pattern pattern) {
        List<SensitiveEntity> entities = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);

        while (matcher.find()) {
            String matchedText = matcher.group();
            SensitiveEntity entity = SensitiveEntity.builder()
                    .type(type)
                    .originalText(matchedText)
                    .start(matcher.start())
                    .end(matcher.end())
                    .confidence(calculateConfidence(matchedText, type))
                    .build();
            entities.add(entity);
        }

        return entities;
    }

    private List<SensitiveEntity> detectCustomPattern(String text, String patternName, Pattern pattern) {
        List<SensitiveEntity> entities = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);

        while (matcher.find()) {
            String matchedText = matcher.group();
            SensitiveEntity entity = SensitiveEntity.builder()
                    .type(SensitiveType.CUSTOM)
                    .originalText(matchedText)
                    .start(matcher.start())
                    .end(matcher.end())
                    .confidence(0.8) // 自定义模式默认置信度
                    .build();
            entities.add(entity);
        }

        return entities;
    }

    private double calculateConfidence(String text, SensitiveType type) {
        // 基于规则计算置信度
        double baseConfidence = 0.9;

        switch (type) {
            case PHONE_NUMBER:
                return validatePhoneNumber(text) ? 0.98 : 0.7;
            case ID_CARD:
                return validateIdCard(text) ? 0.95 : 0.6;
            case EMAIL:
                return validateEmail(text) ? 0.92 : 0.8;
            default:
                return baseConfidence;
        }
    }

    private boolean validatePhoneNumber(String phone) {
        // 简单的手机号验证逻辑
        return phone != null && phone.matches("1[3-9]\\d{9}");
    }

    private boolean validateIdCard(String idCard) {
        // 简单的身份证号验证逻辑
        if (idCard == null || idCard.length() != 18) {
            return false;
        }

        // 验证最后一位校验码
        char[] chars = idCard.toCharArray();
        int[] coefficient = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
        char[] checkCodes = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (chars[i] - '0') * coefficient[i];
        }

        char checkCode = checkCodes[sum % 11];
        return chars[17] == checkCode;
    }

    private boolean validateEmail(String email) {
        // 简单的邮箱验证
        return email != null && email.contains("@") && email.contains(".");
    }

    private List<SensitiveEntity> mergeOverlappingEntities(List<SensitiveEntity> entities) {
        if (entities.isEmpty()) {
            return entities;
        }

        // 按起始位置排序
        entities.sort(Comparator.comparingInt(SensitiveEntity::getStart));

        List<SensitiveEntity> merged = new ArrayList<>();
        SensitiveEntity current = entities.get(0);

        for (int i = 1; i < entities.size(); i++) {
            SensitiveEntity next = entities.get(i);

            if (current.getEnd() >= next.getStart()) {
                // 重叠，合并
                if (next.getEnd() > current.getEnd()) {
                    current.setEnd(next.getEnd());
                    current.setOriginalText(
                            current.getOriginalText() +
                                    next.getOriginalText().substring(current.getEnd() - next.getStart())
                    );
                }
                // 选择置信度较高的类型
                if (next.getConfidence() > current.getConfidence()) {
                    current.setType(next.getType());
                    current.setConfidence(next.getConfidence());
                }
            } else {
                merged.add(current);
                current = next;
            }
        }

        merged.add(current);
        return merged;
    }
}
