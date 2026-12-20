package dev.mmatokovic.pantrio.infra.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(MobileOidcShould.Config.class)
@WebAppConfiguration
@ActiveProfiles("production-oidc")
class MobileOidcShould {

    private static final String PRODUCT = "/api/v2/products/737628064502";
    private static final String ISSUER = "https://identity.example/realms/mobile";
    private static final String AUDIENCE = "pantrio-api";

    @MockitoBean
    private JwtDecoder mobileJwtDecoder;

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
    void allowProductReadForScopedMobilePrincipal() throws Exception {
        when(mobileJwtDecoder.decode("product-principal")).thenReturn(principal("pantrio.product.read", AUDIENCE));
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION, "Bearer product-principal"))
            .andExpect(status().isOk());
    }

    @Test
    void requireAuthenticationForProductRead() throws Exception {
        mvc.perform(get(PRODUCT)).andExpect(status().isUnauthorized());
    }

    @Test
    void requireProductScope() throws Exception {
        when(mobileJwtDecoder.decode("profile-principal")).thenReturn(principal("profile", AUDIENCE));
        mvc.perform(get(PRODUCT).header(HttpHeaders.AUTHORIZATION, "Bearer profile-principal"))
            .andExpect(status().isForbidden());
    }

    @Test
    void keepInventoryClosedToMobilePrincipal() throws Exception {
        when(mobileJwtDecoder.decode("product-principal")).thenReturn(principal("pantrio.product.read", AUDIENCE));
        mvc.perform(get("/api/v2/storages").header(HttpHeaders.AUTHORIZATION, "Bearer product-principal"))
            .andExpect(status().isForbidden());
    }

    @Test
    void requireConfiguredAudienceInTokenClaims() {
        var validator = MobileOidcConfig.tokenValidator(ISSUER, AUDIENCE);
        assertThat(validator.validate(principal("pantrio.product.read", AUDIENCE)).hasErrors()).isFalse();
        assertThat(validator.validate(principal("pantrio.product.read", "different-service")).hasErrors()).isTrue();
    }

    @Test
    void requireHttpsIssuerAndSameOriginKeys() {
        var config = new MobileOidcConfig();
        assertThatThrownBy(() -> config.mobileJwtDecoder("http://identity.example/realms/mobile", ISSUER + "/keys", AUDIENCE))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("HTTPS");
        assertThatThrownBy(() -> config.mobileJwtDecoder(ISSUER, "https://different.example/keys", AUDIENCE))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("issuer origin");
    }

    private static Jwt principal(String scope, String audience) {
        return Jwt.withTokenValue("fixture")
            .header("alg", "RS256")
            .issuer(ISSUER)
            .subject("local-test-person")
            .audience(List.of(audience))
            .expiresAt(Instant.now().plusSeconds(120))
            .claim("scope", scope)
            .build();
    }

    @EnableWebMvc
    @EnableWebSecurity
    @Import({MobileOidcConfig.class, RoutesController.class})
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
