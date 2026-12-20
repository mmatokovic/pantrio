package dev.mmatokovic.pantrio.infra.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.net.MalformedURLException;

@Configuration(proxyBeanMethods = false)
@Profile("production-oidc")
class MobileOidcConfig {

    @Bean
    @Order(1)
    SecurityFilterChain mobileOidcChain(HttpSecurity http, JwtDecoder mobileJwtDecoder) {
        return MobileTokenSecurity.productReadChain(http, mobileJwtDecoder,
            AuthorityAuthorizationManager.hasAuthority("SCOPE_pantrio.product.read"));
    }

    @Bean
    JwtDecoder mobileJwtDecoder(@Value("${pantrio.mobile.oidc.issuer}") String issuer,
                                @Value("${pantrio.mobile.oidc.jwk-set-uri}") String jwkSetUri,
                                @Value("${pantrio.mobile.oidc.audience}") String audience) throws MalformedURLException {
        if (audience.isBlank()) {
            throw new IllegalArgumentException("Pantrio mobile OIDC audience is required");
        }
        return MobileTokenSecurity.decoder(issuer, jwkSetUri, tokenValidator(issuer, audience), SignatureAlgorithm.RS256);
    }

    static OAuth2TokenValidator<Jwt> tokenValidator(String issuer, String audience) {
        return MobileTokenSecurity.tokenValidator(issuer, audience);
    }
}
