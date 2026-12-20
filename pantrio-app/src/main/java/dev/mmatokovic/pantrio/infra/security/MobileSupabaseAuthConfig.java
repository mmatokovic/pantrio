package dev.mmatokovic.pantrio.infra.security;

import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
@Profile("production-supabase-auth")
class MobileSupabaseAuthConfig {

    private static final String AUTHENTICATED = "authenticated";
    private static final String AUTH_PATH = "/auth/v1";
    private static final String JWKS_SUFFIX = "/.well-known/jwks.json";
    private static final int MAX_JWK_SET_BYTES = 256 * 1024;

    @Bean
    @Order(1)
    SecurityFilterChain supabaseMobileChain(HttpSecurity http, JwtDecoder supabaseJwtDecoder) {
        var paths = PathPatternRequestMatcher.withDefaults();
        var operationalEndpoints = new OrRequestMatcher(
            paths.matcher(HttpMethod.GET, "/actuator/health"),
            paths.matcher(HttpMethod.GET, "/actuator/health/**"),
            paths.matcher(HttpMethod.GET, "/actuator/prometheus"));
        return http
            .securityMatcher(new NegatedRequestMatcher(operationalEndpoints))
            .csrf(AbstractHttpConfigurer::disable)
            .cors(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(authz -> authz
                .requestMatchers(HttpMethod.GET, "/api/v2/products/*").authenticated()
                .anyRequest().denyAll())
            .oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.decoder(supabaseJwtDecoder)))
            .build();
    }

    @Bean
    JwtDecoder supabaseJwtDecoder(@Value("${pantrio.mobile.supabase.issuer}") String issuer,
                                  @Value("${pantrio.mobile.supabase.jwk-set-uri}") String jwkSetUri,
                                  @Value("${pantrio.mobile.supabase.allowed-subjects}") String allowedSubjects) throws MalformedURLException {
        var issuerUri = URI.create(issuer);
        if (!"https".equals(issuerUri.getScheme()) || issuerUri.getHost() == null || issuerUri.getRawUserInfo() != null
            || issuerUri.getRawQuery() != null || issuerUri.getRawFragment() != null || issuerUri.getPort() > 65535
            || !AUTH_PATH.equals(issuerUri.getRawPath()) || !(issuer + JWKS_SUFFIX).equals(jwkSetUri)) {
            throw new IllegalArgumentException("Use the Supabase HTTPS /auth/v1 issuer and its exact JWKS endpoint");
        }
        var keysUri = URI.create(jwkSetUri);
        var client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(5));
        var restClient = RestClient.builder().requestFactory(factory).build();
        var keySource = JWKSourceBuilder.<SecurityContext>create(keysUri.toURL(), ignored -> retrieveKeys(restClient, keysUri)).build();
        var decoder = NimbusJwtDecoder.withJwkSource(keySource)
            .jwsAlgorithm(SignatureAlgorithm.RS256)
            .jwsAlgorithm(SignatureAlgorithm.ES256)
            .build();
        decoder.setJwtValidator(pilotValidator(issuer, allowedSubjects));
        return decoder;
    }

    private static Resource retrieveKeys(RestClient client, URI keysUri) throws IOException {
        try {
            return client.get().uri(keysUri).exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new IOException("Unable to retrieve mobile OIDC keys");
                }
                var bytes = response.getBody().readNBytes(MAX_JWK_SET_BYTES + 1);
                if (bytes.length > MAX_JWK_SET_BYTES) {
                    throw new IOException("Mobile OIDC key set is too large");
                }
                return new Resource(new String(bytes, StandardCharsets.UTF_8), "application/json");
            });
        } catch (RestClientException ex) {
            throw new IOException("Unable to retrieve mobile OIDC keys", ex);
        }
    }

    static OAuth2TokenValidator<Jwt> pilotValidator(String issuer, String configuredSubjects) {
        Set<String> allowedSubjects = Arrays.stream(configuredSubjects.split(",", -1))
            .map(String::strip)
            .collect(Collectors.toUnmodifiableSet());
        if (allowedSubjects.stream().anyMatch(subject -> !canonicalUuid(subject))) {
            throw new IllegalArgumentException("Configure at least one canonical Supabase user UUID and no empty entries");
        }
        return new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer),
            new JwtAudienceValidator(AUTHENTICATED),
            new JwtClaimValidator<>(JwtClaimNames.EXP, Objects::nonNull),
            new JwtClaimValidator<>("role", AUTHENTICATED::equals),
            new JwtClaimValidator<>("is_anonymous", Boolean.FALSE::equals),
            new JwtClaimValidator<String>(JwtClaimNames.SUB, subject -> subject != null && allowedSubjects.contains(subject)));
    }

    private static boolean canonicalUuid(String value) {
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
