package com.hdu.apisensitivities.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DesensitizationRequest {
    private String content;
    private String language; // "zh", "en", "mixed"
    private List<String> blacklist;// 本次请求的黑名单
    private List<String> whitelist;// 本次请求的白名单
    private boolean strictMode;
    private String strategy;           // 指定脱敏策略
    private Double confidenceThreshold; // 置信度阈值
    private DesensitizationLevel defaultLevel; // 默认脱敏级别
    private String defaultLevelStr; // 字符串形式的默认脱敏级别，用于前端传参
    private Map<SensitiveType, DesensitizationLevel> typeLevelMap; // 针对特定类型的脱敏级别配置
    
    // 当设置字符串形式的脱敏级别时，自动转换为枚举类型
    public void setDefaultLevelStr(String levelStr) {
        this.defaultLevelStr = levelStr;
        if (levelStr != null) {
            try {
                this.defaultLevel = DesensitizationLevel.valueOf(levelStr);
            } catch (IllegalArgumentException e) {
                // 如果字符串无效，使用默认值PARTIAL
                this.defaultLevel = DesensitizationLevel.PARTIAL;
            }
        }
    }
    
    public String getDefaultLevelStr() {
        return defaultLevelStr;
    }

    // 初始化typeLevelMap为非null，避免空指针
    public Map<SensitiveType, DesensitizationLevel> getTypeLevelMap() {
        if (typeLevelMap == null) {
            typeLevelMap = new HashMap<>();
        }
        return typeLevelMap;
    }
}
