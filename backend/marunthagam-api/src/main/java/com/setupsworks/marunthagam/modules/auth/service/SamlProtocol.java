package com.setupsworks.marunthagam.modules.auth.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.saml2.core.Saml2X509Credential;
import org.springframework.security.saml2.provider.service.authentication.OpenSaml5AuthenticationProvider;
import org.springframework.security.saml2.provider.service.authentication.Saml2AuthenticationToken;
import org.springframework.security.saml2.provider.service.authentication.Saml2RedirectAuthenticationRequest;
import org.springframework.security.saml2.provider.service.authentication.Saml2ResponseAssertionAccessor;
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistration;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/**
 * SAML 2.0 service-provider-initiated sign-in. Signatures and conditions are checked by Spring Security (OpenSAML); on top of that the
 * signed confirmation must answer the request this sign-in sent, so neither an unasked nor a replayed assertion is accepted.
 */
@Component
class SamlProtocol {

    private static final String SAML2_ASSERTION = "urn:oasis:names:tc:SAML:2.0:assertion";

    RelyingPartyRegistration registration(SsoStore.Config c, String entityId, String acs) {
        var certificate = SsoAdminService.certificate(c.samlCertificate());
        return RelyingPartyRegistration.withRegistrationId(c.loginKey()).entityId(entityId).assertionConsumerServiceLocation(acs)
                .assertingPartyMetadata(a -> a.entityId(c.samlEntityId()).singleSignOnServiceLocation(c.samlSsoUrl()).wantAuthnRequestsSigned(false)
                        .verificationX509Credentials(v -> v.add(Saml2X509Credential.verification(certificate))))
                .build();
    }

    String requestUrl(SsoStore.Config c, String entityId, String acs, String requestId, String relayState, Instant now) {
        String xml = "<samlp:AuthnRequest xmlns:samlp=\"urn:oasis:names:tc:SAML:2.0:protocol\" xmlns:saml=\"" + SAML2_ASSERTION + "\" ID=\"" + requestId + "\" Version=\"2.0\" IssueInstant=\""
                + now.truncatedTo(ChronoUnit.SECONDS) + "\" Destination=\"" + escape(c.samlSsoUrl()) + "\" AssertionConsumerServiceURL=\"" + escape(acs)
                + "\" ProtocolBinding=\"urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST\"><saml:Issuer>" + escape(entityId) + "</saml:Issuer></samlp:AuthnRequest>";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflate = new DeflaterOutputStream(bytes, new Deflater(Deflater.DEFLATED, true))) {
            deflate.write(xml.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return c.samlSsoUrl() + (c.samlSsoUrl().contains("?") ? "&" : "?") + "SAMLRequest=" + OidcProtocol.enc(Base64.getEncoder().encodeToString(bytes.toByteArray()))
                + "&RelayState=" + OidcProtocol.enc(relayState);
    }

    /** The email address the validated response vouches for. */
    String email(SsoStore.Config c, String entityId, String acs, String requestId, String relayState, String samlResponse) {
        RelyingPartyRegistration registration = registration(c, entityId, acs);
        try {
            String xml = new String(Base64.getMimeDecoder().decode(samlResponse), StandardCharsets.UTF_8);
            var request = Saml2RedirectAuthenticationRequest.withRelyingPartyRegistration(registration).samlRequest("sent").id(requestId).relayState(relayState)
                    .authenticationRequestUri(c.samlSsoUrl()).build();
            var authentication = new OpenSaml5AuthenticationProvider().authenticate(new Saml2AuthenticationToken(registration, xml, request));
            requireAnswers(xml, requestId);
            var assertion = (Saml2ResponseAssertionAccessor) authentication.getCredentials();
            for (String name : List.of("email", "mail", "http://schemas.xmlsoap.org/ws/2005/05/identity/claims/emailaddress", "urn:oid:0.9.2342.19200300.100.1.3")) {
                List<Object> values = assertion.getAttribute(name);
                if (values != null && !values.isEmpty() && values.getFirst() != null) {
                    return values.getFirst().toString();
                }
            }
            return assertion.getNameId();
        } catch (AuthenticationException | IllegalArgumentException e) {
            throw new SsoRejected("SSO_RESPONSE_INVALID", "the SAML response failed its check: " + e.getMessage());
        }
    }

    /** Every subject confirmation must name our request; there must be at least one. */
    private static void requireAnswers(String xml, String requestId) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var confirmations = document.getElementsByTagNameNS(SAML2_ASSERTION, "SubjectConfirmationData");
            if (confirmations.getLength() == 0) {
                throw new SsoRejected("SSO_RESPONSE_INVALID", "the assertion confirms no request");
            }
            for (int i = 0; i < confirmations.getLength(); i++) {
                if (!requestId.equals(((Element) confirmations.item(i)).getAttribute("InResponseTo"))) {
                    throw new SsoRejected("SSO_RESPONSE_INVALID", "the assertion answers another request");
                }
            }
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new SsoRejected("SSO_RESPONSE_INVALID", "the SAML response couldn't be read");
        }
    }

    String metadata(String entityId, String acs) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><md:EntityDescriptor xmlns:md=\"urn:oasis:names:tc:SAML:2.0:metadata\" entityID=\"" + escape(entityId)
                + "\"><md:SPSSODescriptor protocolSupportEnumeration=\"urn:oasis:names:tc:SAML:2.0:protocol\" WantAssertionsSigned=\"true\">"
                + "<md:NameIDFormat>urn:oasis:names:tc:SAML:1.1:nameid-format:emailAddress</md:NameIDFormat><md:AssertionConsumerService index=\"0\" "
                + "Binding=\"urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST\" Location=\"" + escape(acs) + "\"/></md:SPSSODescriptor></md:EntityDescriptor>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
