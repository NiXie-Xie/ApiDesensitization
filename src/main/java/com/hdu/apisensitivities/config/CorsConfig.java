package com.hdu.apisensitivities.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

@Configuration
public class CorsConfig {

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        // 注意：在本地开发环境中，同时使用allowCredentials和通配符origin会导致CORS错误
        // 由于这是开发环境，我们移除凭证设置以允许通配符源
        // config.setAllowCredentials(true); // 暂时注释掉这行
        
        // 允许所有来源，生产环境中应该限制具体的源
        config.addAllowedOrigin("*");
        // 对于Spring Boot 2.4+，推荐使用addAllowedOriginPattern代替addAllowedOrigin
        // config.addAllowedOriginPattern("*");
        
        // 明确列出常用请求方法
        config.addAllowedMethod("GET");
        config.addAllowedMethod("POST");
        config.addAllowedMethod("PUT");
        config.addAllowedMethod("DELETE");
        config.addAllowedMethod("OPTIONS");
        config.addAllowedMethod("HEAD");
        // 允许所有请求头
        config.addAllowedHeader("*");
        // 暴露所有响应头
        config.addExposedHeader("*");
        // 设置预检请求的缓存时间
        config.setMaxAge(3600L);
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // 对API路径应用CORS配置，特别是健康检查端点
        source.registerCorsConfiguration("/desensitize/**", config);
        // 对所有路径应用CORS配置
        source.registerCorsConfiguration("/**", config);
        
        return new CorsFilter(source);
    }
}