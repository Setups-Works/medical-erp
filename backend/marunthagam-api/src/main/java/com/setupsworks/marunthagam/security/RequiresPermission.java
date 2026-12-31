package com.setupsworks.marunthagam.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The permission ({@code module.resource.action}, never a role name) an endpoint needs. On a controller it covers every
 * endpoint; on a method it replaces the controller's. Checked by {@link PermissionInterceptor} before the request body is
 * read. Rules that depend on the data (is this your branch, is this above your limit) stay in the service.
 */
@Documented
@Target({ ElementType.TYPE, ElementType.METHOD })
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    /** One code, or several when any one of them opens the endpoint. */
    String[] value();
}
