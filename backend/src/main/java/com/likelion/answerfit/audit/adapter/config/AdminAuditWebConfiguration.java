package com.likelion.answerfit.audit.adapter.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.likelion.answerfit.audit.adapter.in.web.AdminReadAuditInterceptor;
import com.likelion.answerfit.audit.application.port.in.RecordAdminRead;

/** 컨트롤러 슬라이스 테스트(@WebMvcTest)에는 서비스가 없어 인터셉터를 붙이지 않는다 */
@Configuration(proxyBeanMethods = false)
public class AdminAuditWebConfiguration implements WebMvcConfigurer {

    private final ObjectProvider<RecordAdminRead> reads;

    public AdminAuditWebConfiguration(ObjectProvider<RecordAdminRead> reads) {
        this.reads = reads;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        RecordAdminRead read = reads.getIfAvailable();
        if (read != null) registry.addInterceptor(new AdminReadAuditInterceptor(read)).addPathPatterns("/api/v1/admin/**");
    }
}
