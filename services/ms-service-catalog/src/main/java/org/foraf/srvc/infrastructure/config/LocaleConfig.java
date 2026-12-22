package org.foraf.srvc.infrastructure.config;

import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

/**
 * Fixes the request locale to English so bean validation messages do not change with the server language or the
 * {@code Accept-Language} header. Clients map errors by field and status, not by text.
 */
@Configuration
public class LocaleConfig {

    @Bean
    LocaleResolver localeResolver() {
        return new FixedLocaleResolver(Locale.ENGLISH);
    }
}
