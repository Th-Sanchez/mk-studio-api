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

## Monitoramento de Uptime (`/api/health`)

O endpoint público `/api/health` responde `GET` e `HEAD` com HTTP `200` e payload `{ "status": "UP", "service": "mk-studio-api", "timestamp": "..." }`.

- **GitHub Actions agendado (`.github/workflows/uptime-check.yml`):** executa a cada 10 minutos (e sob demanda via `workflow_dispatch`), validando HTTP `200` + `status == "UP"`. Para ativá-lo, cadastre a variable `API_HEALTH_URL` em `Settings > Secrets and variables > Actions > Variables` (ex.: `https://<seu-servico>.onrender.com/api/health`).
- **Monitor externo dedicado (recomendado em conjunto):** ferramentas gratuitas como UptimeRobot, Better Stack ou Cron-job.org podem sondar a mesma URL via `GET` ou `HEAD` a cada 5–10 minutos sem sofrer pausa por inatividade de repositório no GitHub Actions, garantindo alertas por e-mail e redução contínua de *cold start* no plano free do Render.

## Segurança e Criptografia (`medical_history`)

Em produção no Supabase, os volumes PostgreSQL e backups utilizam criptografia em repouso AES-256 e tráfego TLS (`sslmode=require`). Como camada adicional de defesa em profundidade para dados clínicos sensíveis (LGPD Art. 11), `mk-studio-api` suporta criptografia autenticada em nível de aplicação (`AES-256-GCM`) para `student_anamneses.medical_history`:

- Defina `APP_MEDICAL_HISTORY_ENCRYPTION_KEY` com uma chave Base64 de 32 bytes (ex.: `openssl rand -base64 32`).
- Registros legados gravados em texto plano continuam sendo lidos de forma transparente e passam a ser re-criptografados ao serem salvos novamente.
- Para rotação sem indisponibilidade, mova a chave anterior para `APP_MEDICAL_HISTORY_ENCRYPTION_PREVIOUS_KEY` enquanto a nova chave fica em `APP_MEDICAL_HISTORY_ENCRYPTION_KEY`.

## Rate Limiting Distribuído (Redis)

Por padrão, o `RateLimitFilter` usa armazenamento em memória (`APP_RATE_LIMIT_STORE=memory`), adequado para uma única instância no plano free. Ao escalar horizontalmente para múltiplas réplicas, ative o armazenamento compartilhado via Redis:

- `APP_RATE_LIMIT_STORE=redis`
- `APP_RATE_LIMIT_REDIS_URL=redis://...` (ou `rediss://...` com TLS, como Upstash ou Render Key Value)
- `APP_RATE_LIMIT_REDIS_FALLBACK_TO_MEMORY=true` (padrão) mantém o serviço operante com fallback em memória caso o Redis sofra indisponibilidade momentânea.

## Backups e Restauração (Supabase / PostgreSQL)

O banco de produção (`mk-studio-gym`, PostgreSQL 17) opera na organização `peluci-devs` em plano **Supabase Free**. Nesse plano, **não há backups diários automáticos nem Point-in-Time Recovery (PITR)** gerenciados pelo Supabase (recursos disponíveis a partir do plano Pro; veja [Supabase Database Backups](https://supabase.com/docs/guides/platform/backups)).

### Rotina manual recomendada (pg_dump)

Execute periodicamente (e sempre antes de migrações sensíveis ou manutenções críticas) um dump lógico em formato customizado (`-Fc`) usando PostgreSQL 17 (`pg_dump`), apontando para a conexão direta ou *Session Pooler* (`sslmode=require`) do Supabase:

```bash
pg_dump \
  --format=custom \
  --no-owner \
  --no-privileges \
  --file="mkstudio-backup-$(date +%Y%m%d-%H%M).dump" \
  "postgresql://postgres.<PROJECT_REF>:<DB_PASSWORD>@<SUPABASE_HOST>:5432/postgres?sslmode=require"
```

- Armazene o arquivo `.dump` em repositório seguro e criptografado fora do provedor (off-site). Nunca versione dumps no Git.
- Guarde também em cofre seguro (separado do arquivo `.dump`) a chave `APP_MEDICAL_HISTORY_ENCRYPTION_KEY` (e `APP_MEDICAL_HISTORY_ENCRYPTION_PREVIOUS_KEY`, caso esteja em rotação): sem essa chave, os registros criptografados em `student_anamneses.medical_history` não podem ser decifrados após uma restauração.

### Teste documentado de restauração (Postgres 17 local / Docker)

Valide periodicamente que o `.dump` é íntegro restaurando em uma instância isolada de PostgreSQL 17:

```bash
# 1. Subir instância temporária isolada de Postgres 17
docker run -d --name mkstudio-restore-test -e POSTGRES_PASSWORD=postgres -p 5439:5432 postgres:17-alpine

# 2. Restaurar o dump lógico
pg_restore \
  --no-owner \
  --no-privileges \
  --clean \
  --if-exists \
  --dbname="postgresql://postgres:postgres@localhost:5439/postgres" \
  mkstudio-backup-YYYYMMDD-HHMM.dump

# 3. Validar schema Flyway e contagem de registros críticos
psql "postgresql://postgres:postgres@localhost:5439/postgres" -c \
  "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank;"
psql "postgresql://postgres:postgres@localhost:5439/postgres" -c \
  "SELECT 'users' AS tbl, COUNT(*) FROM users
   UNION ALL SELECT 'students', COUNT(*) FROM students
   UNION ALL SELECT 'student_anamneses', COUNT(*) FROM student_anamneses
   UNION ALL SELECT 'training_sessions', COUNT(*) FROM training_sessions
   UNION ALL SELECT 'student_payments', COUNT(*) FROM student_payments
   UNION ALL SELECT 'audit_logs', COUNT(*) FROM audit_logs;"

# 4. Encerrar e remover container temporário
docker rm -f mkstudio-restore-test
```
