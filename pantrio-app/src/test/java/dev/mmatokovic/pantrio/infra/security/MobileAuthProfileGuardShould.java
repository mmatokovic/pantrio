package dev.mmatokovic.pantrio.infra.security;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MobileAuthProfileGuardShould {

    @Test
    void rejectConcurrentProvidersBeforeDecoderConfiguration() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("supabase", "production-oidc", "production-supabase-auth");
            context.register(MobileOidcConfig.class, MobileSupabaseAuthConfig.class, MobileAuthProfileGuard.class);
            // Deliberately omit credentials and endpoints: the profile conflict must fail first.
            assertThatThrownBy(context::refresh)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Select only one Pantrio production mobile auth profile");
        }
    }

    @Test
    void leaveTheRenderProfileUnchanged() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("supabase", "production-supabase-auth");
            context.register(MobileAuthProfileGuard.class);
            context.refresh();
            assertThat(context.containsBean("rejectSimultaneousMobileAuthProviders")).isFalse();
        }
    }
}
