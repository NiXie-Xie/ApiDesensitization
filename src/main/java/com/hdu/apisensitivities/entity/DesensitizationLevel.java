package com.hdu.apisensitivities.entity;

/**
 * 脱敏级别枚举
 * - AUTO: 自动脱敏，根据敏感信息类型和上下文自动选择最佳脱敏方式
 * - MASKED: 完全掩码替换，适用于十分重要的敏感信息
 * - PARTIAL: 部分脱敏，保留部分原始信息，适用于需要用户识别的情况
 * - NONE: 不处理，直接展现原始信息，适用于用户直接需要的信息
 */
public enum DesensitizationLevel {
    AUTO,
    MASKED,
    PARTIAL,
    NONE
}