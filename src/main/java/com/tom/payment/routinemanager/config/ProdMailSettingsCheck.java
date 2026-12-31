package com.tom.payment.routinemanager.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.util.StringUtils;

/**
 * Stops a prod start without SMTP settings (F043). Needed because {@code spring.mail.*} binding keeps
 * an unresolved {@code ${MAIL_HOST}} as literal text, and compose passes unset variables as blank.
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class ProdMailSettingsCheck {

    public ProdMailSettingsCheck(@Value("${spring.mail.host}") String host,
                                 @Value("${spring.mail.username}") String username,
                                 @Value("${spring.mail.password}") String password,
                                 @Value("${app.mail.from}") String from) {
        if (!StringUtils.hasText(host) || !StringUtils.hasText(username)
                || !StringUtils.hasText(password) || !StringUtils.hasText(from)) {
            throw new IllegalStateException("MAIL_HOST, MAIL_USERNAME, MAIL_PASSWORD and MAIL_FROM must be set");
        }
    }
}
