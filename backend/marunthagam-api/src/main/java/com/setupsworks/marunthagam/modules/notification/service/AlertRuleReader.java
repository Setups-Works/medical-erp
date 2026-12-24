package com.setupsworks.marunthagam.modules.notification.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.AlertRules;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore.Choice;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore.RuleType;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link AlertRules} over the store: the business's saved choice, else the rule's platform default. No permission check: evaluators are not people. */
@Service
class AlertRuleReader implements AlertRules {

    private final AlertRuleStore store;

    AlertRuleReader(AlertRuleStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public Rule effective(UUID tenantId, String code) {
        RuleType type = store.type(code).orElseThrow(() -> new IllegalArgumentException("Unknown alert rule " + code));
        Choice choice = store.choice(tenantId, code).orElse(null);
        return choice == null ? new Rule(type.defaultEnabled(), type.defaultThreshold())
                : new Rule(choice.enabled(), choice.threshold());
    }
}
