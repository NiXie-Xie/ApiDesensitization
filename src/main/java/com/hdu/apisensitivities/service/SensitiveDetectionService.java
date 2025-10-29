package com.hdu.apisensitivities.service;

import com.hdu.apisensitivities.entity.SensitiveEntity;

import java.util.List;
import java.util.Map;

public interface SensitiveDetectionService {

    //检测文本中的敏感信息
    List<SensitiveEntity> detectSensitiveInfo(String text, String language);

    //批量检测敏感信息
    Map<String, List<SensitiveEntity>> batchDetect(List<String> texts, String language);


    //验证检测准确率
    boolean validateAccuracy(String testDataPath);

    //添加自定义检测规则
    void addCustomPattern(String patternName, String regex);
}
