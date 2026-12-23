package com.setupsworks.meno.modules.auth.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.identity.api.CounterPins;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.security.TenantPolicyGate;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** What a counter computer may ask before a switch (PLT-10): it must be a registered, not retired device of this business. */
@Service
public class CounterSwitchService {

    private final CounterPins pins;
    private final TenantPolicyGate gate;

    CounterSwitchService(CounterPins pins, TenantPolicyGate gate) {
        this.pins = pins;
        this.gate = gate;
    }

    public List<CounterPins.Person> people(String deviceId) {
        requireDevice(deviceId);
        return pins.people();
    }

    void requireDevice(String deviceId) {
        boolean ok = false;
        if (deviceId != null) {
            try {
                ok = gate.deviceActive(TenantContext.requireTenantId(), UUID.fromString(deviceId.trim()));
            } catch (IllegalArgumentException e) {
                ok = false;
            }
        }
        if (!ok) {
            throw new MenoException(HttpStatus.FORBIDDEN, "AUTH_COUNTER_DEVICE_REQUIRED", "Users can only be switched on a registered counter computer.");
        }
    }
}
