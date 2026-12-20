package dev.mmatokovic.pantrio.infra.security;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("production-oidc & production-supabase-auth")
class MobileAuthProfileGuard {

    @Bean
    static BeanFactoryPostProcessor rejectSimultaneousMobileAuthProviders() {
        // Runs before decoder creation and before either security filter chain can serve requests.
        return ignored -> {
            throw new IllegalStateException("Select only one Pantrio production mobile auth profile");
        };
    }
}
