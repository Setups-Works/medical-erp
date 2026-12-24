package com.setupsworks.marunthagam.modules.tenancy.domain;

/**
 * What a support access grant lets the grantee do: look only, or look and help change. The one Java list behind the
 * {@code ck_support_grant_scope} CHECK (V202612171700); change both together.
 */
public enum SupportScope {
    VIEW, ASSIST
}
