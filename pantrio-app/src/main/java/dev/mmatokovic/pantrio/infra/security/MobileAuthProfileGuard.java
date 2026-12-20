package dev.mmatokovic.pantrio.infra.security;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("production-oidc & production-supabase-auth")
class MobileAuthProfileGuard implements BeanFactoryPostProcessor {

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        // Runs before decoder creation and before either security filter chain can serve requests.
        throw new IllegalStateException("Select only one Pantrio production mobile auth profile");
    }
}
