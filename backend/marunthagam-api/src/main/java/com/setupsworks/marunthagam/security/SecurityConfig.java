package com.setupsworks.marunthagam.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig {

    /** PLT-34: a directory's SCIM token is not one of our JWTs, so this path has its own chain; ScimService checks the token. */
    @Bean
    @org.springframework.core.annotation.Order(1)
    SecurityFilterChain scimSecurity(HttpSecurity http) throws Exception {
        http.securityMatcher("/scim/**").csrf(csrf -> csrf.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @org.springframework.core.annotation.Order(2)
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter,
            RateLimitProperties rateLimits, java.time.Clock clock, TenantStatusGate tenantStatus, SupportSessionGate supportGate, ApiClientGate apiClients, ApiIdempotency idempotency, AccountantAccessGate accountantGate, TenantPolicyGate policyGate,
            org.springframework.core.env.Environment env,
            org.springframework.context.ApplicationEventPublisher events) throws Exception {
        // Metrics (Hub #137) are open only when they live on a separate management port, which is never published
        // (docker network / localhost). With no separate port the endpoint is not exposed or stays behind the rules below.
        boolean separateManagementPort = env.getProperty("management.server.port") != null;
        http
                // Stateless API: the access token travels in the Authorization header (not a cookie), so
                // there is nothing for CSRF to ride on. The refresh cookie is HttpOnly + SameSite=Strict and
                // scoped to /api/v1/auth. Revisit if access tokens move into cookies (SECURITY.md §1).
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(b -> b.disable())
                .exceptionHandling(e -> e.accessDeniedHandler(new CrossRealmDeniedHandler(events)))
                .formLogin(f -> f.disable())
                .authorizeHttpRequests(auth -> { if (separateManagementPort) { auth.requestMatchers("/actuator/prometheus").permitAll(); } auth
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh",
                                "/api/v1/auth/logout", "/api/v1/auth/app/login", "/api/v1/auth/app/refresh", "/api/v1/auth/app/logout", "/api/v1/auth/step-up", "/api/v1/auth/signup", "/api/v1/auth/verify-email",
                                "/api/v1/auth/password/forgot", "/api/v1/auth/password/reset", "/api/v1/auth/sso/saml/*/acs").permitAll()
                        // Single sign-on (PLT-33): nobody is signed in until the identity provider answers.
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/sso/*/start", "/api/v1/auth/sso/oidc/callback", "/api/v1/auth/sso/saml/*/metadata").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/signup/options").permitAll()
                        // API keys (ADM-12): the key id and secret in the request are the sign-in.
                        .requestMatchers(HttpMethod.POST, "/api/v1/oauth/token").permitAll()
                        // Accept invitation (PLT-06): the invitee has no account yet; the link token is the key.
                        .requestMatchers(HttpMethod.GET, "/api/v1/invitations/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/invitations/*/accept").permitAll()
                        // Invoice QR (POS-25): whoever scans the printed code has no account; the token is the key.
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/invoice-verification/*").permitAll()
                        // Marunthagam's payment gateway (ADM-10): the signature over the body is checked in the service.
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/billing-gateway/webhook").permitAll()
                        // A business's own Razorpay (POS-08): the signature over the body is checked in the service.
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/payment-gateway/*/webhook").permitAll()
                        // Meta's delivery reports: verified by verify token and request signature in the service.
                        .requestMatchers("/api/v1/public/whatsapp/*").permitAll()
                        .requestMatchers("/api/v1/public/whatsapp-gateway/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/feedback/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/feedback/*").permitAll()
                        // Order tracking (DLV-02): the random token picks the order or the rider.
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/delivery/tracking/*", "/api/v1/public/delivery/riders/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/delivery/riders/*").permitAll()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/public/delivery/riders/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/stores/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/accessibility").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/trust-centre").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/security-disclosure", "/.well-known/security.txt").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/status").permitAll()
                        // Emailed supplier bills (PUR-21): the mail provider has no account; a shared secret is checked.
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/purchase-inbox/mail").permitAll()
                        // Party self-registration (PTY-33): the party has no account; the link token is the key.
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/party-registration/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/party-registration/*").permitAll()
                        // Retailer portal (WHS-10): the retailer is not a Marunthagam user. A one-time link, then its own HttpOnly
                        // session cookie, checked by the portal service; it opens nothing outside this path.
                        .requestMatchers("/api/v1/public/portal/**").permitAll()
                        // OMN-02: the business's own order page; the shop key and order reference are the secrets.
                        .requestMatchers("/api/v1/public/shop/**").permitAll()
                        // Platform staff (ADR-0020): their own login, and their tokens work only under /platform.
                        .requestMatchers(HttpMethod.POST, "/api/v1/platform/auth/login", "/api/v1/platform/auth/mfa/verify",
                                "/api/v1/platform/auth/break-glass").permitAll()
                        .requestMatchers("/api/v1/platform/**").access(PlatformRealm.PLATFORM_ONLY)
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                        // Only exist when MENO_API_DOCS_ENABLED=true (off in production).
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .anyRequest().access(PlatformRealm.TENANT_ONLY); })
                .oauth2ResourceServer(o -> o.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .addFilterAfter(new TenantContextFilter(), BearerTokenAuthenticationFilter.class)
                // A suspended business is refused here, before anything else runs (PLT-15).
                .addFilterAfter(new TenantStatusFilter(tenantStatus), TenantContextFilter.class)
                // A support session may only read, and only while the owner's grant is active (PLT-15).
                .addFilterAfter(new SupportSessionFilter(supportGate), TenantStatusFilter.class)
                // An API key opens only the paths of its scopes, at its own pace, while it is valid (ADM-12).
                .addFilterAfter(new ApiClientFilter(apiClients, idempotency, clock), SupportSessionFilter.class)
                // An external accountant may only read, only while the access is open, and every read is recorded (PLT-27).
                .addFilterAfter(new AccountantAccessFilter(accountantGate), ApiClientFilter.class)
                // The business's own policies: a passkey-only role must register one, bills only from a registered counter device (PLT-35).
                .addFilterAfter(new PolicyFilter(policyGate, clock), AccountantAccessFilter.class)
                // Per user / per tenant ceilings need the verified token, so they sit after TenantContextFilter.
                .addFilterAfter(new AuthenticatedRateLimitFilter(rateLimits, clock), PolicyFilter.class)
                // Before authentication, so floods and oversized bodies are cut off cheaply.
                .addFilterBefore(new RateLimitFilter(rateLimits, clock), BearerTokenAuthenticationFilter.class)
                .addFilterBefore(new RequestSizeFilter(rateLimits), RateLimitFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // bcrypt by default, stored as "{bcrypt}..." so the algorithm can be upgraded later.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    ECKey jwtSigningKey(JwtProperties properties) {
        return SigningKeys.load(properties);
    }

    @Bean
    JwtEncoder jwtEncoder(ECKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwtSigningKey)));
    }

    @Bean
    JwtDecoder jwtDecoder(ECKey jwtSigningKey, JwtProperties properties) throws JOSEException {
        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256,
                new ImmutableJWKSet<>(new JWKSet(jwtSigningKey.toPublicJWK()))));
        // Spring validates exp/nbf/iss below; Nimbus' own claims check would duplicate it.
        processor.setJWTClaimsSetVerifier((claims, context) -> { });
        NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
        return decoder;
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(JwtTokenService.CLAIM_ROLES);
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
