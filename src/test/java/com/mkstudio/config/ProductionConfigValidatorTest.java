package com.mkstudio.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionConfigValidatorTest {

    @Test
    void passesWhenAllRequiredPropertiesAreValid() {
        ProductionConfigValidator validator = new ProductionConfigValidator(validProdEnvironment());

        assertThatCode(validator::afterPropertiesSet).doesNotThrowAnyException();
    }

    @Test
    void failsWhenRequiredPropertiesAreMissingOrBlank() {
        MockEnvironment env = validProdEnvironment()
                .withProperty("app.cors.allowed-origins", "   ");
        // Remove spring.datasource.url recriando o ambiente sem ela
        MockEnvironment missingEnv = new MockEnvironment()
                .withProperty("spring.datasource.username", env.getProperty("spring.datasource.username"))
                .withProperty("spring.datasource.password", env.getProperty("spring.datasource.password"))
                .withProperty("app.cors.allowed-origins", "   ")
                .withProperty("app.security.jwt-secret", env.getProperty("app.security.jwt-secret"))
                .withProperty("app.admin.email", env.getProperty("app.admin.email"))
                .withProperty("app.admin.password", env.getProperty("app.admin.password"));

        ProductionConfigValidator validator = new ProductionConfigValidator(missingEnv);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.url")
                .hasMessageContaining("app.cors.allowed-origins");
    }

    @Test
    void failsWhenJwtSecretUsesDevDefault() {
        MockEnvironment env = validProdEnvironment()
                .withProperty("app.security.jwt-secret",
                        "dev-only-change-this-secret-key-with-at-least-32-characters-123456");

        ProductionConfigValidator validator = new ProductionConfigValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.security.jwt-secret");
    }

    @Test
    void failsWhenAdminPasswordUsesDevDefault() {
        MockEnvironment env = validProdEnvironment()
                .withProperty("app.admin.password", "admin123");

        ProductionConfigValidator validator = new ProductionConfigValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.admin.password");
    }

    @Test
    void failsWhenPropertyContainsUnresolvedPlaceholder() {
        MockEnvironment env = validProdEnvironment()
                .withProperty("spring.datasource.url", "${DB_URL}");

        ProductionConfigValidator validator = new ProductionConfigValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.url");
    }

    private static MockEnvironment validProdEnvironment() {
        return new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.example.com:5432/postgres")
                .withProperty("spring.datasource.username", "postgres.prod")
                .withProperty("spring.datasource.password", "super-secret-db-password")
                .withProperty("app.cors.allowed-origins", "https://mkstudio.vercel.app")
                .withProperty("app.security.jwt-secret", "prod-jwt-secret-with-more-than-32-characters-987654")
                .withProperty("app.admin.email", "personal@mkstudio.com")
                .withProperty("app.admin.password", "strong-admin-password-2026");
    }
}
