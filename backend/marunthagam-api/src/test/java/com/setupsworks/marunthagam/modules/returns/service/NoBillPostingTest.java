package com.setupsworks.marunthagam.modules.returns.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.junit.jupiter.api.Test;

/**
 * Posting a return without its bill pays money out on the shop's word. The controller only asks for
 * returns.sales.manage, so the service must ask for returns.sales.nobill itself.
 */
class NoBillPostingTest {

    private final SettingsFacade settings = mock(SettingsFacade.class);
    private final PermissionChecker permissions = mock(PermissionChecker.class);
    private final NoBillReturnService service = new NoBillReturnService(null, null, null, null, null, null, null, null,
            settings, null, null, null, permissions, null, null, null, Clock.systemUTC());

    @Test
    void needsItsOwnPermission() {
        when(settings.flag("returns.no_bill_allowed")).thenReturn(true);
        assertThatCode(service::requirePosting).doesNotThrowAnyException();
        doThrow(new MarunthagamException(ErrorKind.FORBIDDEN, "COMMON_PERMISSION_DENIED", "no")).when(permissions)
                .require("returns.sales.nobill");
        assertThatThrownBy(service::requirePosting).isInstanceOfSatisfying(MarunthagamException.class,
                e -> org.assertj.core.api.Assertions.assertThat(e.code()).isEqualTo("COMMON_PERMISSION_DENIED"));
    }

    @Test
    void theShopMustStillAllowIt() {
        assertThatThrownBy(service::requirePosting).isInstanceOfSatisfying(MarunthagamException.class,
                e -> org.assertj.core.api.Assertions.assertThat(e.code()).isEqualTo("RETURNS_NO_BILL_OFF"));
    }
}
