package com.hdu.apisensitivities.strategy;

import com.hdu.apisensitivities.entity.DesensitizationLevel;
import com.hdu.apisensitivities.entity.SensitiveEntity;

/**
 * 脱敏策略接口
 */
public interface DesensitizationStrategy {
    /**
     * 脱敏方法
     * @param sensitiveEntity 敏感实体
     * @return 脱敏后的字符串
     */
    String desensitize(SensitiveEntity sensitiveEntity);

    /**
     * 基于脱敏级别的脱敏方法
     * @param sensitiveEntity 敏感实体
     * @param level 脱敏级别
     * @return 脱敏后的字符串
     */
    String desensitizeByLevel(SensitiveEntity sensitiveEntity, DesensitizationLevel level);

    /**
     * 获取策略名称
     * @return 策略名称
     */
    String getStrategyName();
}