package com.setupsworks.marunthagam.security;

import java.util.Arrays;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Enforces {@link RequiresPermission}: 403 {@code COMMON_PERMISSION_DENIED} from {@link PermissionChecker#require}. */
@Configuration(proxyBeanMethods = false)
class PermissionInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private final PermissionChecker permissions;

    PermissionInterceptor(PermissionChecker permissions) {
        this.permissions = permissions;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            RequiresPermission needed = method.getMethodAnnotation(RequiresPermission.class);
            if (needed == null) {
                needed = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RequiresPermission.class);
            }
            if (needed != null && Arrays.stream(needed.value()).noneMatch(permissions::has)) {
                permissions.require(needed.value()[0]);
            }
        }
        return true;
    }
}
