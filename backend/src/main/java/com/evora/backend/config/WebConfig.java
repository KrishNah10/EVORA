package com.evora.backend.config;

import com.evora.backend.security.DeletedAccountGuard;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers the deleted-account guard for every API endpoint. */
@Configuration(proxyBeanMethods = false)
@DatabaseBacked
public class WebConfig implements WebMvcConfigurer {

    private final DeletedAccountGuard deletedAccountGuard;

    public WebConfig(DeletedAccountGuard deletedAccountGuard) {
        this.deletedAccountGuard = deletedAccountGuard;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(deletedAccountGuard).addPathPatterns("/api/v1/**");
    }
}
