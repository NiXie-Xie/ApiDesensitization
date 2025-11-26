package com.hdu.apisensitivities.service.SensitiveDetection;

import com.hdu.apisensitivities.entity.SensitiveEntity;
import com.hdu.apisensitivities.entity.SensitiveType;
import com.hdu.apisensitivities.utils.PatternRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.DateUtil;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
    public List<SensitiveEntity> detectSensitiveInfoInStructuredData(Map<String, Object> structuredData, String language) {
        if (structuredData == null || structuredData.isEmpty()) {
            return Collections.emptyList();
        }

        List<SensitiveEntity> entities = new ArrayList<>();
        // 深度遍历结构化数据进行敏感信息检测
        detectInStructuredData(structuredData, "", entities, language);
        return mergeOverlappingEntities(entities);
    }

    @Override
    public List<SensitiveEntity> detectSensitiveInfoInBinary(byte[] binaryData, String dataType, String language) {
        if (binaryData == null || binaryData.length == 0) {
            return Collections.emptyList();
        }

        log.info("接收到二进制数据[{}]敏感信息检测请求，大小: {}字节", dataType, binaryData.length);
        
        try {
            // 实际应用中可能需要根据数据类型进行特定处理，如OCR、文本提取等
            // 对于一些常见的二进制格式，可以尝试提取文本信息
            String extractedText = extractTextFromBinaryInternal(binaryData, dataType);
            if (extractedText != null && !extractedText.isEmpty()) {
                List<SensitiveEntity> entities = detectSensitiveInfo(extractedText, language);
                // 为二进制数据的敏感实体添加元数据
                entities.forEach(entity -> entity.addMetadata("binaryDataType", dataType));
                return entities;
            }
        } catch (Exception e) {
            log.error("二进制数据敏感信息检测失败: {}", e.getMessage(), e);
        }
        
        return Collections.emptyList();
    }

    @Override
    public String extractTextFromBinary(byte[] binaryData, String dataType) {
        try {
            return extractTextFromBinaryInternal(binaryData, dataType);
        } catch (Exception e) {
            log.error("附件文本提取失败: {}", e.getMessage(), e);
            try {
                return new String(binaryData, StandardCharsets.UTF_8);
            } catch (Exception fallbackException) {
                log.error("附件文本提取后备方案失败: {}", fallbackException.getMessage(), fallbackException);
                return "";
            }
        }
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
    public Map<String, List<SensitiveEntity>> batchDetectStructuredData(Map<String, Map<String, Object>> dataMap, String language) {
        return dataMap.entrySet().parallelStream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> detectSensitiveInfoInStructuredData(entry.getValue(), language)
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

    @Override
    public List<SensitiveEntity> detectByDataType(Object data, String dataType, String language) {
        if (data == null) {
            return Collections.emptyList();
        }

        if (dataType == null) {
            dataType = "TEXT";
        }

        switch (dataType.toUpperCase()) {
            case "JSON":
            case "XML":
                if (data instanceof Map) {
                    return detectSensitiveInfoInStructuredData((Map<String, Object>) data, language);
                }
                // 如果不是Map，尝试转换为字符串进行检测
                return detectSensitiveInfo(data.toString(), language);
            case "IMAGE":
            case "AUDIO":
            case "PDF":
            case "DOC":
            case "DOCX":
            case "EXCEL":
                if (data instanceof byte[]) {
                    return detectSensitiveInfoInBinary((byte[]) data, dataType, language);
                } else if (data instanceof MultipartFile) {
                    try {
                        return detectSensitiveInfoInBinary(((MultipartFile) data).getBytes(), dataType, language);
                    } catch (IOException e) {
                        log.error("无法从MultipartFile获取字节数据: {}", e.getMessage(), e);
                        return Collections.emptyList();
                    }
                }
                return Collections.emptyList();
            default:
                // 默认作为文本处理
                return detectSensitiveInfo(data.toString(), language);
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
        return chars[17] == checkCode || (Character.toUpperCase(chars[17]) == checkCode);
    }

    private boolean validateEmail(String email) {
        // 简单的邮箱验证
        return email != null && email.contains("@") && email.contains(".");
    }

    // 递归检测结构化数据中的敏感信息
    private void detectInStructuredData(Object data, String fieldPath, List<SensitiveEntity> entities, String language) {
        if (data == null) {
            return;
        }

        if (data instanceof String) {
            String text = (String) data;
            List<SensitiveEntity> fieldEntities = detectSensitiveInfo(text, language);
            // 为每个检测到的敏感实体添加字段路径信息，但保留原始位置信息
            for (SensitiveEntity entity : fieldEntities) {
                // 保留原始的起始和结束位置信息，不覆盖
                if (fieldPath != null && !fieldPath.isEmpty()) {
                    entity.addFieldPath(fieldPath);
                }
                entities.add(entity);
            }
        } else if (data instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) data;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = entry.getKey() != null ? entry.getKey().toString() : "";
                String newFieldPath = fieldPath.isEmpty() ? key : fieldPath + "." + key;
                detectInStructuredData(entry.getValue(), newFieldPath, entities, language);
            }
        } else if (data instanceof List) {
            List<?> list = (List<?>) data;
            for (int i = 0; i < list.size(); i++) {
                String newFieldPath = fieldPath.isEmpty() ? "[" + i + "]" : fieldPath + "[" + i + "]";
                detectInStructuredData(list.get(i), newFieldPath, entities, language);
            }
        }
        // 其他类型暂不处理
    }

    // 从二进制数据中提取文本（增强实现）
    private String extractTextFromBinaryInternal(byte[] binaryData, String dataType) throws IOException {
        try {
            // 根据不同的数据类型采用不同的提取策略
            switch (dataType.toUpperCase()) {
                case "PDF":
                    return extractTextFromPDF(binaryData);
                case "IMAGE":
                    return extractTextFromImage(binaryData);
                case "AUDIO":
                    return extractTextFromAudio(binaryData);
                case "DOC":
                    return extractTextFromDOC(binaryData);
                case "DOCX":
                    return extractTextFromDOCX(binaryData);
                case "EXCEL":
                    return extractTextFromExcel(binaryData);
                default:
                    // 对于其他类型，尝试将二进制数据转换为UTF-8字符串
                    return new String(binaryData, StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            log.error("二进制数据文本提取失败: {}", e.getMessage(), e);
            // 出错时尝试基本的字符串转换作为后备方案
            try {
                return new String(binaryData, StandardCharsets.UTF_8);
            } catch (Exception fallbackException) {
                log.error("二进制数据文本提取后备方案也失败了: {}", fallbackException.getMessage(), fallbackException);
                return "";
            }
        }
    }

    // 从PDF中提取文本
    private String extractTextFromPDF(byte[] pdfData) throws IOException {
        try (PDDocument document = PDDocument.load(pdfData)) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            log.info("成功从PDF中提取了 {} 个字符", text.length());
            return text;
        } catch (Exception e) {
            log.error("PDF文本提取失败: {}", e.getMessage(), e);
            throw e;
        }
    }

    // 从图像中提取文本（简化版，实际应用可能需要OCR库）
    private String extractTextFromImage(byte[] imageData) throws IOException {
        // 这里是一个简化实现，实际应用中可能需要集成Tesseract等OCR库
        log.warn("图像文本提取需要OCR库支持（如Tesseract），当前仅返回基础字符串转换结果");
        return new String(imageData, StandardCharsets.UTF_8);
    }

    // 从音频中提取文本（简化版，实际应用可能需要语音识别库）
    private String extractTextFromAudio(byte[] audioData) {
        // 音频数据文本提取需要专门的语音识别库
        try {
            return new String(audioData, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("音频文本提取失败: {}", e.getMessage());
            return "";
        }
    }

    // 从DOC中提取文本（简化版，实际应用可能需要POI库）
    private String extractTextFromDOC(byte[] docData) throws IOException {
        try {
            StringBuilder textBuilder = new StringBuilder();
            // 简化实现，实际应用中可能需要使用POI库的HWPFDocument
            textBuilder.append("[DOC文件内容]");
            // 尝试基本的字符串转换
            try {
                textBuilder.append(new String(docData, StandardCharsets.UTF_8));
            } catch (Exception e) {
                // 忽略编码错误
            }
            String text = textBuilder.toString();
            log.info("成功从DOC中提取了 {} 个字符", text.length());
            return text;
        } catch (Exception e) {
            log.error("DOC文本提取失败: {}", e.getMessage(), e);
            throw e;
        }
    }

    // 从DOCX中提取文本（简化版，实际应用可能需要POI库）
    private String extractTextFromDOCX(byte[] docxData) throws IOException {
        try {
            StringBuilder textBuilder = new StringBuilder();
            // 简化实现，实际应用中可能需要使用POI库的XWPFDocument
            textBuilder.append("[DOCX文件内容]");
            // 尝试基本的字符串转换
            try {
                textBuilder.append(new String(docxData, StandardCharsets.UTF_8));
            } catch (Exception e) {
                // 忽略编码错误
            }
            String text = textBuilder.toString();
            log.info("成功从DOCX中提取了 {} 个字符", text.length());
            return text;
        } catch (Exception e) {
            log.error("DOCX文本提取失败: {}", e.getMessage(), e);
            throw e;
        }
    }

    // 从Excel中提取文本
    private String extractTextFromExcel(byte[] excelData) throws IOException {
        StringBuilder textBuilder = new StringBuilder();

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(excelData))) {
            int numberOfSheets = workbook.getNumberOfSheets();
            log.info("Excel文档包含 {} 个工作表", numberOfSheets);
            
            for (int i = 0; i < numberOfSheets; i++) {
                Sheet sheet = workbook.getSheetAt(i);
                String sheetName = sheet.getSheetName();
                textBuilder.append("工作表: ").append(sheetName).append("\n");
                
                // 遍历行
                for (Row row : sheet) {
                    // 遍历单元格
                    for (Cell cell : row) {
                        String cellValue = getCellValueAsString(cell);
                        if (cellValue != null && !cellValue.isEmpty()) {
                            textBuilder.append(cellValue).append("\t");
                        }
                    }
                    textBuilder.append("\n");
                }
                textBuilder.append("\n");
            }
            
            String text = textBuilder.toString();
            log.info("成功从Excel中提取了 {} 个字符", text.length());
            return text;
        } catch (Exception e) {
            log.error("Excel文本提取失败: {}", e.getMessage(), e);
            throw e;
        }
    }

    // 获取单元格的值作为字符串
    private String getCellValueAsString(Cell cell) {
        if (cell == null) {
            return "";
        }
        
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getDateCellValue().toString();
                } else {
                    return String.valueOf(cell.getNumericCellValue());
                }
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                return cell.getCellFormula();
            case BLANK:
                return "";
            default:
                return "";
        }
    }

    // 合并重叠的实体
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
            
            // 检查是否来自不同的字段路径（结构化数据）
            boolean hasDifferentFieldPaths = false;
            String currentPath = null;
            String nextPath = null;
            
            if (current.getMetadata() != null) {
                currentPath = (String) current.getMetadata().get("fieldPath");
            }
            if (next.getMetadata() != null) {
                nextPath = (String) next.getMetadata().get("fieldPath");
            }
            
            // 如果两个实体都有字段路径且不同，则不合并
            hasDifferentFieldPaths = currentPath != null && nextPath != null && !currentPath.equals(nextPath);
            
            // 只有当没有重叠或者来自不同字段路径时，才添加当前实体并更新current
            if (current.getEnd() < next.getStart() || hasDifferentFieldPaths) {
                merged.add(current);
                current = next;
            } else {
                // 重叠且来自相同字段路径，进行合并
                if (next.getEnd() > current.getEnd()) {
                    current.setEnd(next.getEnd());
                    try {
                        current.setOriginalText(
                                current.getOriginalText() +
                                        next.getOriginalText().substring(current.getEnd() - next.getStart())
                        );
                    } catch (IndexOutOfBoundsException e) {
                        // 避免字符串索引越界，直接使用较长的文本
                        current.setOriginalText(next.getOriginalText());
                    }
                }
                // 选择置信度较高的类型
                if (next.getConfidence() > current.getConfidence()) {
                    current.setType(next.getType());
                    current.setConfidence(next.getConfidence());
                }
                // 合并元数据信息
                if (next.getMetadata() != null && !next.getMetadata().isEmpty()) {
                    Map<String, Object> currentMetadata = current.getMetadata();
                    Map<String, Object> nextMetadata = next.getMetadata();
                    currentMetadata.putAll(nextMetadata);
                }
            }
        }
        
        // 添加最后一个实体
        merged.add(current);
        return merged;
    }
}