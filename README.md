# mk-studio-api

API REST do **MK STUDIO** construída em **Java 25 (LTS) + Spring Boot 4.2.0 + Maven + PostgreSQL + Flyway**.

## Pré-requisitos
- Docker Desktop (para PostgreSQL local e testes de integração via Testcontainers)
- Java 25 (LTS) + Maven (ou IntelliJ IDEA com JDK 25 configurado)

## Como rodar localmente

1. Subir o PostgreSQL:
```bash
docker compose up -d
```

2. (Opcional) Configurar variáveis de ambiente com base em `.env.example` — em desenvolvimento local, o `application.yml` já possui valores padrão funcionais.

3. Rodar a aplicação:
```bash
mvn spring-boot:run
```

4. Verificar saúde da API:
```text
GET http://localhost:8080/api/health
```

## Testes

- **Unitários e slice WebMvc (rápidos, via Surefire — exclui `*IntegrationTest`):**
```bash
mvn test
```

- **Suíte completa + empacotamento + integração com PostgreSQL 17 (Testcontainers via Failsafe):**
```bash
mvn verify
```

## CI/CD e Deploy no Render

O workflow `.github/workflows/ci.yml` executa em paralelo `unit-tests`, `integration-tests` (`mvn package -DskipTests` + `failsafe:integration-test failsafe:verify` com PostgreSQL 17 em Testcontainers) e `security-audit` (Trivy `HIGH,CRITICAL`). Em pushes na branch `main`, o job `deploy` só é executado após todos passarem.

Para ativar o deploy automático no Render apenas após CI verde:
1. No painel do Render (serviço `mk-studio-api`), copie a **Deploy Hook URL** e desative o **Auto-Deploy** direto por push.
2. No GitHub (`Settings > Secrets and variables > Actions`), cadastre o secret `RENDER_DEPLOY_HOOK_URL` com essa URL.

## Versionamento e Releases

Este repositório adota [SemVer 2.0.0](https://semver.org/lang/pt-BR/) (`vMAJOR.MINOR.PATCH`) e mantém o histórico de mudanças em `CHANGELOG.md`.

Para publicar uma nova versão:
1. Atualize `<version>` em `pom.xml` e mova os itens de `## [Unreleased]` para `## [X.Y.Z] - AAAA-MM-DD` em `CHANGELOG.md`.
2. Faça o commit e crie uma tag anotada:
```bash
git tag -a vX.Y.Z -m "Release vX.Y.Z"
git push origin main --follow-tags
```
3. O workflow `.github/workflows/release.yml` valida o alinhamento entre a tag e o `pom.xml`, extrai as notas do `CHANGELOG.md` e cria a GitHub Release automaticamente.
