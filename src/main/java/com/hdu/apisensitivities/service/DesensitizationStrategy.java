package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import com.hdu.apisensitivities.entity.DesensitizationLevel;

import java.util.List;
import java.util.Set;

public interface DesensitizationStrategy {

    //脱敏处理多个实体
    String desensitize(String text, List<SensitiveEntity> sensitiveEntities);
    
    //脱敏处理单个实体
    String desensitizeSingle(String text, SensitiveEntity entity);
    
    //脱敏处理单个实体（带级别参数）
    String desensitizeSingle(String text, SensitiveEntity entity, DesensitizationLevel level);

    //支持的类型
    Set<SensitiveType> supportedTypes();
}
