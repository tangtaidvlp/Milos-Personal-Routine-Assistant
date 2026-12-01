package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Reflection on/off for everyone ({@code app.reflection.enabled}, F024). Off when missing.
 *
 * @param enabled false hides Reflection: its endpoints answer 404 and Buddy has no reflection tools
 */
@ConfigurationProperties("app.reflection")
public record ReflectionProperties(boolean enabled) {
}
