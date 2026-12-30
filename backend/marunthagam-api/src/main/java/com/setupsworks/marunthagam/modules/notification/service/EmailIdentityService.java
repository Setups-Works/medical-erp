package com.setupsworks.marunthagam.modules.notification.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.BusinessName;
import com.setupsworks.marunthagam.modules.notification.api.EmailIdentity;
import com.setupsworks.marunthagam.modules.notification.repository.EmailSettingStore;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link EmailIdentity} from the business's email settings. */
@Service
class EmailIdentityService implements EmailIdentity {

    private final EmailSettingStore settings;
    private final ObjectProvider<BusinessName> names;

    EmailIdentityService(EmailSettingStore settings, ObjectProvider<BusinessName> names) {
        this.settings = settings;
        this.names = names;
    }

    @Override
    @Transactional(readOnly = true)
    public Identity of(UUID tenantId) {
        EmailSettingStore.Setting s = settings.find(tenantId).orElse(null);
        String name = s == null ? null : s.senderName();
        if (name == null) {
            BusinessName business = names.getIfAvailable();
            name = business == null ? null : business.of(tenantId).orElse(null);
        }
        return new Identity(name, s == null ? null : s.replyTo());
    }
}
