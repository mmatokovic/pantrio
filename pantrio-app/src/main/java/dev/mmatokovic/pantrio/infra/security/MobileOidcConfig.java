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
import java.util.Objects;

@Configuration(proxyBeanMethods = false)
@Profile("production-oidc")
class MobileOidcConfig {

    private static final int MAX_JWK_SET_BYTES = 256 * 1024;

    @Bean
    @Order(1)
    SecurityFilterChain mobileOidcChain(HttpSecurity http, JwtDecoder mobileJwtDecoder) {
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
                .requestMatchers(HttpMethod.GET, "/api/v2/products/*").hasAuthority("SCOPE_pantrio.product.read")
                .anyRequest().denyAll())
            .oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.decoder(mobileJwtDecoder)))
            .build();
    }

    @Bean
    JwtDecoder mobileJwtDecoder(@Value("${pantrio.mobile.oidc.issuer}") String issuer,
                                @Value("${pantrio.mobile.oidc.jwk-set-uri}") String jwkSetUri,
                                @Value("${pantrio.mobile.oidc.audience}") String audience) throws MalformedURLException {
        URI issuerUri = requireHttps(issuer, "issuer");
        URI keysUri = requireHttps(jwkSetUri, "JWK set URI");
        if (!issuerUri.getHost().equalsIgnoreCase(keysUri.getHost()) || port(issuerUri) != port(keysUri)) {
            throw new IllegalArgumentException("Pantrio mobile OIDC JWK set URI must share the issuer origin");
        }
        if (audience.isBlank()) {
            throw new IllegalArgumentException("Pantrio mobile OIDC audience is required");
        }
        var client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(5));
        var restClient = RestClient.builder().requestFactory(factory).build();
        var keySource = JWKSourceBuilder.<SecurityContext>create(keysUri.toURL(), ignored -> retrieveKeys(restClient, keysUri)).build();
        var decoder = NimbusJwtDecoder.withJwkSource(keySource).build();
        decoder.setJwtValidator(tokenValidator(issuer, audience));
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

    static OAuth2TokenValidator<Jwt> tokenValidator(String issuer, String audience) {
        return new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer),
            new JwtAudienceValidator(audience),
            new JwtClaimValidator<String>(JwtClaimNames.SUB, subject -> subject != null && !subject.isBlank()),
            new JwtClaimValidator<>(JwtClaimNames.EXP, Objects::nonNull));
    }

    private static URI requireHttps(String value, String property) {
        var uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
            || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getPort() > 65535) {
            throw new IllegalArgumentException("Pantrio mobile OIDC " + property + " must be a direct HTTPS URL");
        }
        return uri;
    }

    private static int port(URI uri) {
        return uri.getPort() == -1 ? 443 : uri.getPort();
    }
}
