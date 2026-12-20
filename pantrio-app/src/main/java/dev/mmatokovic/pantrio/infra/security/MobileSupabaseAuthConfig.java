package dev.mmatokovic.pantrio.infra.security;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.net.MalformedURLException;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
@Profile("production-supabase-auth")
class MobileSupabaseAuthConfig {

    private static final String AUTHENTICATED = "authenticated";
    private static final String AUTH_PATH = "/auth/v1";
    private static final String JWKS_SUFFIX = "/.well-known/jwks.json";

    MobileSupabaseAuthConfig(Environment environment) {
        if (environment.matchesProfiles("production-oidc")) {
            throw new IllegalStateException("Select only one Pantrio production mobile auth profile");
        }
    }

    @Bean
    @Order(1)
    SecurityFilterChain supabaseMobileChain(HttpSecurity http, JwtDecoder supabaseJwtDecoder) {
        return MobileTokenSecurity.productReadChain(http, supabaseJwtDecoder, AuthenticatedAuthorizationManager.authenticated());
    }

    @Bean
    JwtDecoder supabaseJwtDecoder(@Value("${pantrio.mobile.supabase.issuer}") String issuer,
                                  @Value("${pantrio.mobile.supabase.jwk-set-uri}") String jwkSetUri,
                                  @Value("${pantrio.mobile.supabase.allowed-subjects}") String allowedSubjects) throws MalformedURLException {
        var issuerUri = MobileTokenSecurity.requireHttps(issuer, "Supabase issuer");
        if (!AUTH_PATH.equals(issuerUri.getRawPath()) || !(issuer + JWKS_SUFFIX).equals(jwkSetUri)) {
            throw new IllegalArgumentException("Use the Supabase /auth/v1 issuer and its exact JWKS endpoint");
        }
        return MobileTokenSecurity.decoder(issuer, jwkSetUri, pilotValidator(issuer, allowedSubjects),
            SignatureAlgorithm.RS256, SignatureAlgorithm.ES256);
    }

    static OAuth2TokenValidator<Jwt> pilotValidator(String issuer, String configuredSubjects) {
        Set<String> allowedSubjects = Arrays.stream(configuredSubjects.split(",", -1))
            .map(String::strip)
            .collect(Collectors.toUnmodifiableSet());
        if (allowedSubjects.stream().anyMatch(subject -> !canonicalUuid(subject))) {
            throw new IllegalArgumentException("Configure at least one canonical Supabase user UUID and no empty entries");
        }
        return new DelegatingOAuth2TokenValidator<>(
            MobileTokenSecurity.tokenValidator(issuer, AUTHENTICATED),
            new JwtClaimValidator<>("role", AUTHENTICATED::equals),
            new JwtClaimValidator<>("is_anonymous", Boolean.FALSE::equals),
            new JwtClaimValidator<String>(JwtClaimNames.SUB, subject -> subject != null && allowedSubjects.contains(subject)));
    }

    private static boolean canonicalUuid(@Nullable String value) {
        if (value == null || value.length() != 36) {
            return false;
        }
        try {
            return UUID.fromString(value).toString().equals(value);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
