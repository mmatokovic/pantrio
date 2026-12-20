package dev.mmatokovic.pantrio.infra.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(MobileSupabaseAuthShould.Config.class)
@WebAppConfiguration
@ActiveProfiles("production-supabase-auth")
class MobileSupabaseAuthShould {

    private static final String PRODUCT = "/api/v2/products/737628064502";
    private static final String ISSUER = "https://pantrio-test.supabase.co/auth/v1";
    private static final String PILOT = "5ca5880d-7538-4fe1-91e1-23a9e3be0591";
    private static final String OTHER = "c942782a-a074-4bb9-9086-6960044ceab1";
    private static final String AUTHENTICATED = "authenticated";
    private static final String RSA = "test-rsa";
    private static final String EC = "test-ec";

    private static final List<JWK> TEST_KEYS = generateKeys();

    @TestBean(methodName = "fixtureDecoder")
    private JwtDecoder supabaseJwtDecoder;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(springSecurityFilterChain).build();
    }

    @Test
    void allowApprovedPilotWithEitherSupportedAsymmetricKey() throws Exception {
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.RS256, RSA, PILOT, false))).andExpect(status().isOk());
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.ES256, EC, PILOT, false))).andExpect(status().isOk());
    }

    @Test
    void rejectAuthenticatedUserOutsidePilotList() throws Exception {
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.RS256, RSA, OTHER, false))).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectSupabaseAnonymousSessionEvenWhenSubjectIsListed() throws Exception {
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.RS256, RSA, PILOT, true))).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectAuthenticatedUserFromAnotherIssuerOrAudience() throws Exception {
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.RS256, RSA, PILOT, false, "https://other.example/auth/v1", AUTHENTICATED)))
            .andExpect(status().isUnauthorized());
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.ES256, EC, PILOT, false, ISSUER, "another-service")))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void keepInventoryClosedToApprovedPilot() throws Exception {
        mvc.perform(get("/api/v2/storages").header(HttpHeaders.AUTHORIZATION,
            bearer(SignatureAlgorithm.ES256, EC, PILOT, false))).andExpect(status().isForbidden());
    }

    @Test
    void rejectMissingBearer() throws Exception {
        mvc.perform(get(PRODUCT)).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectEmptyOrInvalidPilotList() {
        assertThatThrownBy(() -> MobileSupabaseAuthConfig.pilotValidator(ISSUER, ""))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MobileSupabaseAuthConfig.pilotValidator(ISSUER, PILOT + ","))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MobileSupabaseAuthConfig.pilotValidator(ISSUER, "not-a-user-id"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectConflictingProfilesAndIncorrectJwkEndpoint() {
        var conflicting = new MockEnvironment().withProperty("spring.profiles.active", "production-oidc,production-supabase-auth");
        assertThatThrownBy(() -> new MobileSupabaseAuthConfig(conflicting))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("only one");
        var config = new MobileSupabaseAuthConfig(new MockEnvironment());
        assertThatThrownBy(() -> config.supabaseJwtDecoder(ISSUER, "https://elsewhere.example/auth/v1/.well-known/jwks.json", PILOT))
            .isInstanceOf(IllegalArgumentException.class);
    }

    static JwtDecoder fixtureDecoder() {
        var verificationKeySet = new JWKSet(TEST_KEYS.stream().map(JWK::toPublicJWK).toList());
        var decoder = NimbusJwtDecoder.withJwkSource(new ImmutableJWKSet<>(verificationKeySet))
            .jwsAlgorithm(SignatureAlgorithm.RS256)
            .jwsAlgorithm(SignatureAlgorithm.ES256)
            .build();
        decoder.setJwtValidator(MobileSupabaseAuthConfig.pilotValidator(ISSUER, PILOT));
        return decoder;
    }

    private static String bearer(SignatureAlgorithm algorithm, String keyId, String subject, boolean anonymous) {
        return bearer(algorithm, keyId, subject, anonymous, ISSUER, AUTHENTICATED);
    }

    private static String bearer(SignatureAlgorithm algorithm, String keyId, String subject, boolean anonymous,
                                 String issuer, String audience) {
        var encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(TEST_KEYS)));
        var claims = JwtClaimsSet.builder()
            .issuer(issuer)
            .audience(List.of(audience))
            .subject(subject)
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(120))
            .claim("role", AUTHENTICATED)
            .claim("is_anonymous", anonymous)
            .build();
        var header = JwsHeader.with(algorithm).keyId(keyId).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static List<JWK> generateKeys() {
        try {
            return List.of(new RSAKeyGenerator(2048).keyID(RSA).generate(), new ECKeyGenerator(Curve.P_256).keyID(EC).generate());
        } catch (JOSEException ex) {
            throw new IllegalStateException("Could not create ephemeral local test keys", ex);
        }
    }

    @EnableWebMvc
    @EnableWebSecurity
    @Import({MobileSupabaseAuthConfig.class, RoutesController.class})
    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
    }

    @RestController
    static class RoutesController {

        @GetMapping({PRODUCT, "/api/v2/storages"})
        ResponseEntity<String> sample() {
            return ResponseEntity.ok("fixture");
        }
    }
}
