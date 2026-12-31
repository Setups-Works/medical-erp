package com.setupsworks.marunthagam.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rules from root AGENTS.md that no compiler checks, enforced for every author (human or any AI agent):
 * <ul>
 * <li>Rule 10, every write is audited: a module service with a writing {@code @Transactional} method records through
 * {@link AuditRecorder}.</li>
 * <li>Rule 3, every endpoint gets a cross-tenant test: each tenant-scoped controller's base path is called from an
 * integration test that uses {@code CrossTenantSupport}.</li>
 * </ul>
 * Exceptions are listed below with the reason; adding one is a review decision, not a way to get green.
 */
class AgentGuardsTest {

    private static final JavaClasses MODULES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.setupsworks.marunthagam.modules");

    /** Services that write but have nothing a tenant would audit, with why. */
    private static final Map<String, String> NOT_AUDITED = Map.ofEntries(
            Map.entry("audit.service.AuditRecorderService", "it is the audit trail"),
            Map.entry("catalog.service.ItemMastersService", "only delegates to the brand, manufacturer, category, unit, salt and composition services, which audit each master they add"),
            Map.entry("sales.service.OfflineCatalogueService", "a read for the desktop counter; its only write is the computer's own last-synced time (sync::api)"),
            Map.entry("sales.service.RetailerOrderingService", "every write goes through SalesOrderService, which records it"),
            Map.entry("subscription.service.LicenseConsoleService", "Marunthagam staff realm: every change goes to license_event (insert-only, with staff and reason) and platform_change"),
            Map.entry("subscription.service.LicenseInvoiceService", "Marunthagam staff realm: invoices are insert-only with created_by, and every write goes to platform_change"),
            Map.entry("platform.service.BreakGlassReminderService", "scheduled system job in the Marunthagam staff realm, no tenant to audit into: each reminder is itself a security alert row"),
            Map.entry("subscription.service.TenantBillingService", "writes only from Marunthagam staff (payment received), each recorded in platform_change; the tenant side only reads"),
            Map.entry("platform.service.ReliabilityService", "Marunthagam staff realm (ADR-0020), no tenant to audit into: every write goes to platform_change, the staff change log"),
            Map.entry("inventory.service.StockReservationFacade", "called by the held bill and sales order services, which audit the document that reserves or releases; a claim moves no stock"),
            Map.entry("purchase.service.PurchaseAttachmentService", "only delegates to files Attachments, which audits every attach and removal"),
            Map.entry("compliance.service.ScheduleRegisterRecorderService", "only delegates to PrescriptionService.capture, which audits the prescription it creates"),
            Map.entry("identity.service.CredentialService", "failed-attempt counters on sign-in; the sign-in itself is audited in auth"),
            Map.entry("identity.service.SignupService", "creates the tenant; there is no tenant to audit into until it commits (follow-up)"),
            Map.entry("identity.service.BootstrapOwner", "start-up bootstrap of the first owner, no request"),
            Map.entry("identity.service.EmailVerificationService", "marks a token used; no tenant data changes besides the verified flag (follow-up)"),
            Map.entry("identity.service.MobileVerificationService", "OTP send / verify; no tenant data changes besides the verified flag (follow-up)"),
            Map.entry("auth.service.PasswordResetService", "the reset itself is audited by identity PasswordAccountService"),
            Map.entry("tenancy.service.TenantService", "creates the tenant row at sign-up (follow-up with SignupService)"),
            Map.entry("reporting.service.PaymentReminderRunner", "reads open bills and hands them to party, which sends and records the notices; it writes nothing itself"),
            Map.entry("party.service.LicenceReminderService", "sends notices and remembers which were sent; no business record changes"),
            Map.entry("party.service.PaymentReminderDeliveryService", "sends notices and remembers which were sent; setting the rule is audited by PaymentReminderService"),
            Map.entry("reporting.service.CustomerHistoryService", "read-only history page; its prescriptions() call is writable only because the compliance facade appends the access event and audit entry per prescription shown"),
            Map.entry("platform.service.PlatformAuthService", "Marunthagam staff realm, not tenant data"),
            Map.entry("platform.service.SupportSessionService", "staff action: a platform_change row, and the support_access_event row the owner reads is written by platform_support_open() in the same statement"),
            Map.entry("platform.service.ReferenceDataService", "platform reference lists; loads keep their own history table"),
            Map.entry("subscription.service.PlanService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("subscription.service.SubscriptionAdminService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.CustomerStatusService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.PlatformChangeLogService", "writes platform_change itself: the staff realm audit"),
            Map.entry("identity.service.UserShortcutService", "a person's own key preferences, not business data"),
            Map.entry("tenancy.service.MyLanguageService", "a person's own screen language, not business data"),
            Map.entry("inventory.service.SaleStockService", "ledger writes inside a sale, which is audited as the invoice"),
            Map.entry("inventory.service.DamagedStockLedger", "ledger writes inside an adjustment, return or destruction, which is audited as the document"),
            Map.entry("inventory.service.StockReturnService", "ledger writes inside a return posting, which is audited as the return"),
            Map.entry("pricing.service.OfferEngine", "writes offer_use inside a counter sale; the invoice audit entry lists each offer and what it took off"),
            Map.entry("inventory.service.StockReceiptService", "ledger writes inside a purchase, which is audited as the document"),
            Map.entry("platform.service.ReleaseAdminService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.OnboardingPipelineService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.HelpCallService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.StatusNoticeService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.PrivilegedAccessService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.PrivilegedGate", "consumes an approval inside the gated action, whose own service logs the platform_change row"),
            Map.entry("platform.service.WebAuthnService", "key enrolment and challenges are logged as platform_change rows by PrivilegedAccessService and PlatformAuthService"),
            Map.entry("platform.service.DisclosureCreditService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.EmailTemplateAdminService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.SecurityAssuranceService", "Marunthagam staff changes go to platform_change, not a tenant audit"),
            Map.entry("platform.service.SecurityMonitoringService", "Marunthagam staff changes go to platform_change; its event writer is the security log itself"),
            Map.entry("platform.service.PlatformBootstrap", "start-up bootstrap of the first platform admin"),
            Map.entry("notification.service.AlertEvaluationService", "raises notices and remembers which findings were delivered (alert_delivery); no business record changes"),
            Map.entry("notification.service.NotificationCentreService", "personal inbox state (read marks) and system notices, no business data"),
            Map.entry("crm.service.RefillService", "its only business write, the message settings, is audited by MessageSettingService; sent reminders are kept in crm_message_log"),
            Map.entry("reporting.service.ReportCentreService", "a person's own favourites, recent reports and saved filters, not business data"));

    /** Controller base paths without a tenant (public or Marunthagam staff), with why. */
    private static final Map<String, String> NO_TENANT = Map.ofEntries(
            Map.entry("/api/v1/auth/sso", "single sign-on round trip: nobody is signed in until the identity provider's answer passes (SingleSignOnIntegrationTest)"),
            Map.entry("/scim/v2", "a directory's own token, not a user's; its business comes from the token (SingleSignOnIntegrationTest)"),
            Map.entry("/api/v1/auth", "public sign-in / refresh / verification: before a tenant is known"),
            Map.entry("/api/v1/auth/password", "public password reset by link"),
            Map.entry("/api/v1/auth/signup", "public sign-up creates the tenant"),
            Map.entry("/api/v1/invitations/{token}", "public invitation link (the token picks the tenant)"),
            Map.entry("/api/v1/platform/auth", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/reference-data", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/releases", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/security", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/plans", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/reference", "shared reference lists (PIN codes, IFSC), the same for every tenant"),
            Map.entry("/api/v1/platform/security/disclosure-credits", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/onboarding", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/email-templates", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/platform/status/notices", "Marunthagam staff realm (ADR-0020)"),
            Map.entry("/api/v1/public/trust-centre", "public trust centre (configuration text; no tenant data)"),
            Map.entry("/api/v1/public/status", "public service status (published incidents and maintenance; no tenant data)"),
            Map.entry("/api/v1/public/security-disclosure", "public disclosure policy and hall of fame (configuration and published credits; no tenant data)"),
            Map.entry("/.well-known/security.txt", "public security.txt (RFC 9116; configuration only)"),
            Map.entry("/api/v1/public/accessibility", "public accessibility statement (configuration text; no tenant data)"),
            Map.entry("/api/v1/public/invoice-verification/{token}", "public invoice QR page (the random token picks the invoice; shows no customer data)"),
            Map.entry("/api/v1/public/stores/{slug}", "public page of a branch, shown only when the business published it (StorePageIntegrationTest)"),
            Map.entry("/api/v1/public/delivery", "public order tracking and rider pages (the random token picks the order or rider; DeliveryTrackingIntegrationTest)"),
            Map.entry("/api/v1/public/feedback/{token}", "public feedback form behind the link on a bill (the random token picks the bill; shows the shop name, bill number and date only)"));

    @Test
    void servicesThatWriteRecordAnAuditEntry() {
        Set<String> missing = new TreeSet<>();
        for (JavaClass c : MODULES) {
            if (!c.isAnnotatedWith(Service.class) || !writes(c)) {
                continue;
            }
            boolean records = c.getAllFields().stream().anyMatch(f -> f.getRawType().isAssignableTo(AuditRecorder.class));
            String name = c.getName().replace("com.setupsworks.marunthagam.modules.", "");
            if (!records && !NOT_AUDITED.containsKey(name)) {
                missing.add(name);
            }
        }
        assertThat(missing)
                .as("Services with writing @Transactional methods but no AuditRecorder (root AGENTS.md rule 10). "
                        + "Record every write with AuditRecorder, or add the class to NOT_AUDITED with the reason.")
                .isEmpty();
    }

    @Test
    void everyTenantEndpointHasACrossTenantTest() {
        List<String> testSources = testSourcesUsingCrossTenantSupport();
        Set<String> missing = new TreeSet<>();
        for (JavaClass c : MODULES) {
            if (!c.isAnnotatedWith(RestController.class) || !c.isAnnotatedWith(RequestMapping.class)) {
                continue;
            }
            RequestMapping mapping = c.getAnnotationOfType(RequestMapping.class);
            String[] paths = mapping.path().length > 0 ? mapping.path() : mapping.value();
            for (String path : paths) {
                if (NO_TENANT.containsKey(path)) {
                    continue;
                }
                if (testSources.stream().noneMatch(src -> src.contains("\"" + path))) {
                    missing.add(path + " (" + c.getSimpleName() + ")");
                }
            }
        }
        assertThat(missing)
                .as("Tenant endpoints that no integration test using CrossTenantSupport calls (root AGENTS.md rule 3). "
                        + "Add a test that signs up two tenants and proves the other tenant's data is invisible.")
                .isEmpty();
    }

    @Test
    void exceptionListsStayHonest() {
        // An exception for a class or path that no longer exists hides nothing and must be removed.
        Set<String> services = new TreeSet<>();
        Set<String> paths = new TreeSet<>();
        for (JavaClass c : MODULES) {
            services.add(c.getName().replace("com.setupsworks.marunthagam.modules.", ""));
            if (c.isAnnotatedWith(RequestMapping.class)) {
                RequestMapping m = c.getAnnotationOfType(RequestMapping.class);
                paths.addAll(List.of(m.path().length > 0 ? m.path() : m.value()));
            }
        }
        assertThat(services).as("NOT_AUDITED names a class that doesn't exist").containsAll(NOT_AUDITED.keySet());
        assertThat(paths).as("NO_TENANT names a path that no controller has").containsAll(NO_TENANT.keySet());
    }

    /** A writing @Transactional method: class- or method-level, not readOnly. */
    private static boolean writes(JavaClass c) {
        boolean classWrites = c.isAnnotatedWith(Transactional.class)
                && !c.getAnnotationOfType(Transactional.class).readOnly();
        for (JavaMethod m : c.getMethods()) {
            if (!m.getModifiers().contains(com.tngtech.archunit.core.domain.JavaModifier.PUBLIC)) {
                continue;
            }
            if (m.isAnnotatedWith(Transactional.class)) {
                if (!m.getAnnotationOfType(Transactional.class).readOnly()) {
                    return true;
                }
            } else if (classWrites) {
                return true;
            }
        }
        return false;
    }

    private static List<String> testSourcesUsingCrossTenantSupport() {
        try (Stream<Path> files = Files.walk(Path.of("src/test/java"))) {
            // Only real integration tests count: not this guard or the support class (both mention every path).
            return files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/architecture/") && !p.toString().contains("/support/"))
                    .map(AgentGuardsTest::read)
                    .filter(src -> src.contains("CrossTenantSupport.signUp")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
