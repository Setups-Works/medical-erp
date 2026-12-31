package com.setupsworks.marunthagam.modules.subscription.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.setupsworks.marunthagam.modules.subscription.service.LicenseStatusService;

/** LIC-05: one place that stops new records when the license does not allow them. */
@Configuration
class LicenseEnforcementConfig implements WebMvcConfigurer {

    private final ObjectProvider<LicenseStatusService> status;

    LicenseEnforcementConfig(ObjectProvider<LicenseStatusService> status) {
        this.status = status;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                LicenseStatusService service = status.getIfAvailable();
                if (service != null && "POST".equals(request.getMethod())) {
                    service.requireAllowed(request.getRequestURI().substring(request.getContextPath().length()));
                }
                return true;
            }
        }).addPathPatterns("/api/v1/**");
    }
}
