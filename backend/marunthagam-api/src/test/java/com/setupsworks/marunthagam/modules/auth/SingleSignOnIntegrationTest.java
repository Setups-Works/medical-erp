package com.setupsworks.marunthagam.modules.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * PLT-33 / PLT-34 against a local fake OpenID provider and a fake SAML provider that really signs: sign-in, just-in-time people, enforce and
 * break-glass, forged, stale and replayed answers, another business, and SCIM. Made-up data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sso-terms",
        "meno.rate-limit.enabled=false",
        "meno.auth.sso.allow-insecure-providers=true",
        "meno.security.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.security.vault.key-id=test"
})
@AutoConfigureMockMvc
class SingleSignOnIntegrationTest {

    private static final String A = "/api/v1/admin/sso";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @MockitoBean
    EmailSender emailSender;

    private static HttpServer idp;
    private static String issuer;
    private static RSAKey oidcKey;
    private static final Map<String, JWTClaimsSet.Builder> CODES = new HashMap<>();
    private static final List<String> TOKEN_FORMS = new ArrayList<>();
    private static PrivateKey samlKey;
    private static X509Certificate samlCertificate;

    @BeforeAll
    static void providers() throws Exception {
        oidcKey = new RSAKeyGenerator(2048).keyID("k1").generate();
        idp = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + idp.getAddress().getPort();
        idp.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            String body;
            try {
                if (path.endsWith("openid-configuration")) {
                    body = "{\"issuer\":\"" + issuer + "\",\"authorization_endpoint\":\"" + issuer + "/authorize\",\"token_endpoint\":\"" + issuer + "/token\",\"jwks_uri\":\"" + issuer + "/keys\"}";
                } else if (path.equals("/keys")) {
                    body = new JWKSet(oidcKey.toPublicJWK()).toString();
                } else {
                    Map<String, String> form = query(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    TOKEN_FORMS.add(form.toString());
                    var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), CODES.get(form.get("code")).build());
                    jwt.sign(new RSASSASigner(oidcKey));
                    body = "{\"id_token\":\"" + jwt.serialize() + "\",\"token_type\":\"Bearer\"}";
                }
            } catch (Exception e) {
                throw new IOException(e);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, bytes.length);
            x.getResponseBody().write(bytes);
            x.close();
        });
        idp.start();
        Path store = Files.createTempDirectory("saml").resolve("idp.p12");
        Process keytool = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(), "-genkeypair", "-alias", "idp", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "2", "-dname", "CN=Fake IdP", "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", "changeit", "-keypass", "changeit").inheritIO().start();
        assertThat(keytool.waitFor()).isZero();
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(store)) {
            keys.load(in, "changeit".toCharArray());
        }
        samlKey = (PrivateKey) keys.getKey("idp", "changeit".toCharArray());
        samlCertificate = (X509Certificate) keys.getCertificate("idp");
    }

    @AfterAll
    static void stop() {
        idp.stop(0);
    }

    private static Map<String, String> query(String text) {
        Map<String, String> out = new HashMap<>();
        for (String pair : text.split("&")) {
            int eq = pair.indexOf('=');
            out.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return out;
    }

    private ResultActions save(String bearer, String body, Integer version) throws Exception {
        var req = put(A).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (version != null) {
            req.header("If-Match", "\"" + version + "\"");
        }
        return mvc.perform(req);
    }

    private static String oidcBody(boolean enforced, boolean jit) {
        return "{\"protocol\":\"OIDC\",\"enabled\":true,\"enforced\":" + enforced + ",\"justInTime\":" + jit + ",\"defaultRole\":\"ACCOUNTANT\",\"allowedDomains\":[\"shop-a.example\"],"
                + "\"oidcIssuer\":\"" + issuer + "\",\"oidcClientId\":\"meno-client\",\"oidcClientSecret\":\"s3cret\"}";
    }

    private record Begun(String key, String state, String location) {
    }

    private Begun begin(String key) throws Exception {
        MvcResult r = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/sso/" + key + "/start")).andExpect(status().isFound()).andReturn();
        return new Begun(key, r.getResponse().getCookie("meno_sso").getValue(), r.getResponse().getHeader("Location"));
    }

    private static JWTClaimsSet.Builder claims(String nonce, String email) {
        return new JWTClaimsSet.Builder().issuer(issuer).audience("meno-client").expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("nonce", nonce).claim("email", email)
                .claim("name", "Directory Person");
    }

    private MvcResult callback(String code, String state, String cookie) throws Exception {
        var req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/sso/oidc/callback").param("code", code).param("state", state);
        if (cookie != null) {
            req.cookie(new jakarta.servlet.http.Cookie("meno_sso", cookie));
        }
        return mvc.perform(req).andExpect(status().isSeeOther()).andReturn();
    }

    /** One whole OIDC round trip; the claims may be bent. */
    private MvcResult oidc(String key, String email, java.util.function.UnaryOperator<JWTClaimsSet.Builder> bend) throws Exception {
        Begun b = begin(key);
        Map<String, String> sent = query(URI.create(b.location()).getRawQuery());
        assertThat(sent).containsEntry("client_id", "meno-client").containsEntry("code_challenge_method", "S256").containsEntry("state", b.state());
        String code = UUID.randomUUID().toString();
        CODES.put(code, bend.apply(claims(sent.get("nonce"), email)));
        return callback(code, b.state(), b.state());
    }

    private static boolean signedIn(MvcResult r) {
        return r.getResponse().getHeaders("Set-Cookie").stream().anyMatch(c -> c.startsWith("meno_refresh=") && !c.startsWith("meno_refresh=;"));
    }

    private String keyOf(SignedUp who) {
        return (String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select login_key from sso_config where tenant_id = ?", String.class, who.tenantId()));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void openIdSignsInThePeopleOfThatBusinessOnlyAndRefusesAnythingBent() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sso-a", "sso-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "sso-b", "sso-terms");
        String b = owner.bearer();
        String accountant = staff(owner, "ACCOUNTANT");

        get(b, A).andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(false));
        get(accountant, A).andExpect(status().isForbidden());
        save(accountant, oidcBody(false, true), null).andExpect(status().isForbidden());
        save(b, "{\"protocol\":\"LDAP\",\"enabled\":false,\"enforced\":false,\"justInTime\":false}", null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("protocol"));
        save(b, oidcBody(false, true).replace("shop-a.example", "not a domain"), null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("allowedDomains"));
        save(b, oidcBody(false, true).replace("ACCOUNTANT", "OWNER"), null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("defaultRole"));
        save(b, oidcBody(false, true), null).andExpect(status().isOk()).andExpect(jsonPath("$.oidcSecretSet").value(true)).andExpect(jsonPath("$.oidcClientSecret").doesNotExist()).andExpect(jsonPath("$.signInUrl").isNotEmpty());
        save(b, oidcBody(false, true), null).andExpect(status().isConflict());
        String key = keyOf(owner);

        // A new person from an allowed domain is created with the default role and signed in.
        MvcResult first = oidc(key, "new.person@shop-a.example", c -> c);
        assertThat(first.getResponse().getHeader("Location")).endsWith("/dashboard/");
        assertThat(signedIn(first)).isTrue();
        assertThat(TOKEN_FORMS.getLast()).contains("client_secret=s3cret", "code_verifier");
        assertThat((String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select r.role from app_user u join user_role r on r.user_id = u.id where u.tenant_id = ? and u.email = 'new.person@shop-a.example'", String.class, owner.tenantId()))).isEqualTo("ACCOUNTANT");

        // Another domain, another business's person, a wrong audience / nonce / issuer, an expired or unverified answer: none signs in.
        String otherEmail = (String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select email from app_user where tenant_id = ?", String.class, other.tenantId()));
        for (var bent : new Object[][] {
                { "x@elsewhere.example", null }, { otherEmail, null }, { "a@shop-a.example", "aud" }, { "a@shop-a.example", "nonce" }, { "a@shop-a.example", "iss" },
                { "a@shop-a.example", "exp" }, { "a@shop-a.example", "unverified" } }) {
            MvcResult r = oidc(key, (String) bent[0], c -> switch (String.valueOf(bent[1])) {
                case "aud" -> c.audience("someone-else");
                case "nonce" -> c.claim("nonce", "other");
                case "iss" -> c.issuer("https://evil.example");
                case "exp" -> c.expirationTime(Date.from(Instant.now().minusSeconds(5)));
                case "unverified" -> c.claim("email_verified", false);
                default -> c;
            });
            assertThat(signedIn(r)).as(String.valueOf(bent[0]) + bent[1]).isFalse();
            assertThat(r.getResponse().getHeader("Location")).contains("ssoError=");
        }

        // The state is good once, and only in the browser that started.
        Begun begun = begin(key);
        String code = "once";
        CODES.put(code, claims(query(URI.create(begun.location()).getRawQuery()).get("nonce"), "new.person@shop-a.example"));
        assertThat(signedIn(callback(code, begun.state(), null))).isFalse();
        assertThat(signedIn(callback(code, begun.state(), "another"))).isFalse();
        assertThat(signedIn(callback(code, begun.state(), begun.state()))).isTrue();
        assertThat(signedIn(callback(code, begun.state(), begun.state()))).isFalse();

        // Enforced: passwords stop working except for the break-glass owner.
        String staffEmail = (String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select u.email from app_user u join user_role r on r.user_id = u.id where u.tenant_id = ? and r.role = 'ACCOUNTANT' and u.email <> 'new.person@shop-a.example'", String.class, owner.tenantId()));
        login(staffEmail, "staff-pass-12345").andExpect(status().isOk());
        int version = JsonPath.read(get(b, A).andReturn().getResponse().getContentAsString(), "$.version");
        save(b, oidcBody(true, false), version).andExpect(status().isOk()).andExpect(jsonPath("$.enforced").value(true));
        login(staffEmail, "staff-pass-12345").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_SSO_REQUIRED"));
        String ownerEmail = (String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select u.email from app_user u join user_role r on r.user_id = u.id where u.tenant_id = ? and r.role = 'OWNER'", String.class, owner.tenantId()));
        login(ownerEmail, "tenant-pass-123").andExpect(status().isOk());

        // Row security: the other business sees none of it.
        get(other.bearer(), A).andExpect(jsonPath("$.configured").value(false)).andExpect(jsonPath("$.scimTokens.length()").value(0));
        assertThat((Long) jdbc.queryForObject("select count(*) from sso_config", Long.class)).isZero();
    }

    @Test
    void samlAcceptsOnlyASignedAnswerToItsOwnRequest() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sso-c", "sso-terms");
        String pem = Base64.getEncoder().encodeToString(samlCertificate.getEncoded());
        save(owner.bearer(), "{\"protocol\":\"SAML\",\"enabled\":true,\"enforced\":false,\"justInTime\":true,\"defaultRole\":\"ACCOUNTANT\",\"allowedDomains\":[\"shop-c.example\"],"
                + "\"samlEntityId\":\"urn:fake-idp\",\"samlSsoUrl\":\"" + issuer + "/saml\",\"samlCertificate\":\"" + pem + "\"}", null).andExpect(status().isOk());
        String key = keyOf(owner);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/sso/saml/" + key + "/metadata")).andExpect(status().isOk());

        assertThat(signedIn(saml(key, "p@shop-c.example", null, true))).isTrue();
        // Unsigned, tampered after signing, answering another request: none signs in.
        for (String fault : new String[] { "unsigned", "tampered", "other-request" }) {
            MvcResult r = saml(key, "q@shop-c.example", fault, false);
            assertThat(signedIn(r)).as(fault).isFalse();
            assertThat(r.getResponse().getHeader("Location")).contains("ssoError=SSO_RESPONSE_INVALID");
        }
    }

    private MvcResult saml(String key, String email, String fault, boolean replayToo) throws Exception {
        Begun b = begin(key);
        Map<String, String> sent = query(URI.create(b.location()).getRawQuery());
        byte[] packed = Base64.getDecoder().decode(sent.get("SAMLRequest"));
        String request = new String(new InflaterInputStream(new ByteArrayInputStream(packed), new Inflater(true)).readAllBytes(), StandardCharsets.UTF_8);
        String requestId = request.replaceAll("(?s).*\\sID=\"([^\"]+)\".*", "$1");
        String acs = request.replaceAll("(?s).*AssertionConsumerServiceURL=\"([^\"]+)\".*", "$1");
        String sp = request.replaceAll("(?s).*<saml:Issuer>([^<]+)</saml:Issuer>.*", "$1");
        String response = response("other-request".equals(fault) ? "_somethingelse" : requestId, acs, sp, email, !"unsigned".equals(fault));
        if ("tampered".equals(fault)) {
            response = response.replace(email, "owner@shop-c.example");
        }
        String encoded = Base64.getEncoder().encodeToString(response.getBytes(StandardCharsets.UTF_8));
        var req = post("/api/v1/auth/sso/saml/" + key + "/acs").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("SAMLResponse", encoded).param("RelayState", b.state())
                .cookie(new jakarta.servlet.http.Cookie("meno_sso", b.state()));
        MvcResult result = mvc.perform(req).andExpect(status().isSeeOther()).andReturn();
        if (replayToo) {
            assertThat(signedIn(mvc.perform(req).andReturn())).as("replay").isFalse();
        }
        return result;
    }

    private static String response(String requestId, String acs, String sp, String email, boolean sign) throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String until = now.plusSeconds(300).toString();
        String xml = "<samlp:Response xmlns:samlp=\"urn:oasis:names:tc:SAML:2.0:protocol\" xmlns:saml=\"urn:oasis:names:tc:SAML:2.0:assertion\" ID=\"_r" + UUID.randomUUID() + "\" Version=\"2.0\" IssueInstant=\"" + now
                + "\" Destination=\"" + acs + "\" InResponseTo=\"" + requestId + "\"><saml:Issuer>urn:fake-idp</saml:Issuer><samlp:Status><samlp:StatusCode Value=\"urn:oasis:names:tc:SAML:2.0:status:Success\"/></samlp:Status>"
                + "<saml:Assertion ID=\"_a" + UUID.randomUUID() + "\" Version=\"2.0\" IssueInstant=\"" + now + "\"><saml:Issuer>urn:fake-idp</saml:Issuer><saml:Subject><saml:NameID>" + email
                + "</saml:NameID><saml:SubjectConfirmation Method=\"urn:oasis:names:tc:SAML:2.0:cm:bearer\"><saml:SubjectConfirmationData InResponseTo=\"" + requestId + "\" NotOnOrAfter=\"" + until + "\" Recipient=\"" + acs
                + "\"/></saml:SubjectConfirmation></saml:Subject><saml:Conditions NotBefore=\"" + now.minusSeconds(60) + "\" NotOnOrAfter=\"" + until + "\"><saml:AudienceRestriction><saml:Audience>" + sp
                + "</saml:Audience></saml:AudienceRestriction></saml:Conditions><saml:AuthnStatement AuthnInstant=\"" + now + "\"><saml:AuthnContext><saml:AuthnContextClassRef>urn:oasis:names:tc:SAML:2.0:ac:classes:PasswordProtectedTransport</saml:AuthnContextClassRef></saml:AuthnContext></saml:AuthnStatement></saml:Assertion></samlp:Response>";
        if (!sign) {
            return xml;
        }
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        Element assertion = (Element) doc.getElementsByTagNameNS("urn:oasis:names:tc:SAML:2.0:assertion", "Assertion").item(0);
        assertion.setIdAttribute("ID", true);
        XMLSignatureFactory dsig = XMLSignatureFactory.getInstance("DOM");
        var reference = dsig.newReference("#" + assertion.getAttribute("ID"), dsig.newDigestMethod(DigestMethod.SHA256, null),
                List.of(dsig.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null), dsig.newTransform(CanonicalizationMethod.EXCLUSIVE, (TransformParameterSpec) null)), null, null);
        var info = dsig.newSignedInfo(dsig.newCanonicalizationMethod(CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null),
                dsig.newSignatureMethod("http://www.w3.org/2001/04/xmldsig-more#rsa-sha256", null), List.of(reference));
        var context = new DOMSignContext(samlKey, assertion, assertion.getFirstChild().getNextSibling());
        context.setDefaultNamespacePrefix("ds");
        dsig.newXMLSignature(info, null).sign(context);
        StringWriter out = new StringWriter();
        TransformerFactory.newInstance().newTransformer().transform(new DOMSource(doc), new StreamResult(out));
        return out.toString();
    }

    @Test
    void aDirectoryCreatesAndSwitchesOffOnlyItsOwnBusinesssPeople() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sso-d", "sso-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "sso-e", "sso-terms");
        mvc.perform(post(A + "/scim-tokens").header("Authorization", owner.bearer())).andExpect(status().isConflict());
        save(owner.bearer(), oidcBody(false, true).replace("shop-a.example", "shop-d.example"), null).andExpect(status().isOk());
        String created = mvc.perform(post(A + "/scim-tokens").header("Authorization", owner.bearer())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String token = "Bearer " + JsonPath.read(created, "$.token");
        String tokenId = JsonPath.read(created, "$.id");
        save(other.bearer(), oidcBody(false, true).replace("shop-a.example", "shop-e.example"), null).andExpect(status().isOk());
        String theirs = "Bearer " + JsonPath.read(mvc.perform(post(A + "/scim-tokens").header("Authorization", other.bearer())).andReturn().getResponse().getContentAsString(), "$.token");

        scim(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/scim/v2/Users"), "Bearer nonsense", null).andExpect(status().isUnauthorized());
        scim(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/scim/v2/ServiceProviderConfig"), token, null).andExpect(status().isOk());
        String person = "{\"userName\":\"Meera@shop-d.example\",\"name\":{\"givenName\":\"Meera\",\"familyName\":\"N\"},\"externalId\":\"ext-1\",\"active\":true}";
        String made = scim(post("/scim/v2/Users"), token, person).andExpect(status().isCreated()).andExpect(jsonPath("$.userName").value("meera@shop-d.example")).andExpect(jsonPath("$.displayName").value("Meera N")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        scim(post("/scim/v2/Users"), token, person).andExpect(status().isConflict());
        scim(post("/scim/v2/Users"), token, person.replace("shop-d.example", "gmail.example")).andExpect(status().isBadRequest());
        scim(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/scim/v2/Users").param("filter", "userName eq \"meera@shop-d.example\""), token, null).andExpect(jsonPath("$.totalResults").value(1)).andExpect(jsonPath("$.Resources[0].externalId").value("ext-1"));
        scim(patch("/scim/v2/Users/" + id), token, "{\"Operations\":[{\"op\":\"Replace\",\"path\":\"active\",\"value\":\"False\"}]}").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        scim(put("/scim/v2/Users/" + id), token, person.replace("Meera\",", "Meera R\",")).andExpect(jsonPath("$.active").value(true));
        scim(delete("/scim/v2/Users/" + id), token, null).andExpect(status().isNoContent());
        scim(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/scim/v2/Users/" + id), token, null).andExpect(jsonPath("$.active").value(false));

        // Another business's token neither sees nor touches the person; the owner can't be switched off; a revoked token stops.
        scim(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/scim/v2/Users/" + id), theirs, null).andExpect(status().isNotFound());
        scim(delete("/scim/v2/Users/" + id), theirs, null).andExpect(status().isNotFound());
        UUID ownerId = owner.userId();
        scim(delete("/scim/v2/Users/" + ownerId), token, null).andExpect(status().isConflict());
        mvc.perform(delete(A + "/scim-tokens/" + tokenId).header("Authorization", other.bearer())).andExpect(status().isNotFound());
        mvc.perform(delete(A + "/scim-tokens/" + tokenId).header("Authorization", owner.bearer())).andExpect(status().isNoContent());
        scim(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/scim/v2/Users"), token, null).andExpect(status().isUnauthorized());
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from scim_token where token_hash like 'scim_%'", Long.class))).isZero();
    }

    private ResultActions scim(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String token, String body) throws Exception {
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req.header("Authorization", token));
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                .header("Authorization", bearer));
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

}
