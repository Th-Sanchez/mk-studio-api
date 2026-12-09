package com.mkstudio.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Validação de inicialização do perfil {@code prod}: falha imediatamente se alguma
 * propriedade obrigatória estiver ausente ou ainda usar um valor de desenvolvimento.
 */
@Component
@Profile("prod")
public class ProductionConfigValidator implements InitializingBean {

    private static final List<String> REQUIRED_PROPERTIES = List.of(
            "spring.datasource.url",
            "spring.datasource.username",
            "spring.datasource.password",
            "app.cors.allowed-origins",
            "app.security.jwt-secret",
            "app.admin.email",
            "app.admin.password"
    );

    private static final String DEV_JWT_SECRET = "dev-only-change-this-secret-key-with-at-least-32-characters-123456";
    private static final String DEV_ADMIN_PASSWORD = "admin123";

    private final Environment environment;

    public ProductionConfigValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> problems = new ArrayList<>();

        for (String property : REQUIRED_PROPERTIES) {
            String value = resolveOrNull(property);
            if (value == null || value.isBlank()) {
                problems.add(property + " não definida");
            }
        }

        if (DEV_JWT_SECRET.equals(resolveOrNull("app.security.jwt-secret"))) {
            problems.add("app.security.jwt-secret está com o valor de desenvolvimento");
        }
        if (DEV_ADMIN_PASSWORD.equals(resolveOrNull("app.admin.password"))) {
            problems.add("app.admin.password está com o valor de desenvolvimento");
        }

        if (!problems.isEmpty()) {
            throw new IllegalStateException(
                    "Configuração de produção inválida: " + String.join("; ", problems)
                            + ". Verifique as variáveis de ambiente do serviço."
            );
        }
    }

    private String resolveOrNull(String property) {
        try {
            return environment.getProperty(property);
        } catch (IllegalArgumentException unresolvedPlaceholder) {
            return null;
        }
    }
}
