# Changelog

Todas as mudanças relevantes da API do **MK STUDIO** (`mk-studio-api`) são documentadas neste arquivo.

O formato segue [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e este projeto adota [Versionamento Semântico](https://semver.org/lang/pt-BR/) (`MAJOR.MINOR.PATCH`).

## [Unreleased]

### Security
- Autenticação migrada para cookies `HttpOnly` (`mk_access_token`, TTL padrão 15 min) + *refresh tokens* rotativos com detecção de reutilização por família (`V12__create_refresh_tokens.sql`, `POST /api/auth/refresh`, `POST /api/auth/logout` e `GET /api/auth/me`) e proteção CSRF *Double-Submit Cookie* (`mk_csrf_token` + header `X-XSRF-TOKEN`) mantendo compatibilidade com `Authorization: Bearer` (`PEL-21`).

### Added
- Gestão financeira e controle de mensalidades (`PEL-11` Fase 2): migração Flyway `V11__create_student_payments.sql`, endpoints `/api/admin/payments` (resumo financeiro mensal em centavos com detecção de atraso, histórico por aluno, criação de cobranças, baixa com forma de pagamento, reabertura, cancelamento e exclusão) restritos a `ADMIN` e eventos de auditoria `PAYMENT_*`.
- Agenda de sessões e controle de presença (`PEL-11` Fase 1): migração Flyway `V10__create_training_sessions.sql`, endpoints `/api/admin/sessions` (listagem por intervalo, criação com detecção de conflito de horário `409`, atualização, check-in de presença e histórico de frequência do aluno em `/students/{studentId}`), regras RBAC liberando leitura e check-in para `INSTRUCTOR` e eventos de auditoria `SESSION_*`.
- Armazenamento distribuído opcional via Redis (Lettuce + script Lua atômico de janela fixa) para `RateLimitFilter` através de `APP_RATE_LIMIT_STORE=redis` e `APP_RATE_LIMIT_REDIS_URL`, com fallback seguro em memória e testes de integração contra Redis 7 real.
- Criptografia autenticada opcional em nível de aplicação (`AES-256-GCM`) para `student_anamneses.medical_history` via `APP_MEDICAL_HISTORY_ENCRYPTION_KEY` e suporte a rotação de chaves (`APP_MEDICAL_HISTORY_ENCRYPTION_PREVIOUS_KEY`), mantendo compatibilidade de leitura com registros JSONB legados em texto plano.
- Workflow agendado `.github/workflows/uptime-check.yml` para monitoramento periódico do `/api/health` (`API_HEALTH_URL`) e cobertura de requisições `HEAD /api/health` em `SecurityWebMvcTest`.

## [1.0.0] - 2026-12-14

### Added
- Auto-cadastro público com anamnese completa (`POST /api/public/registrations`), histórico de saúde em JSONB, cálculo de alertas de saúde e assinatura digital com metadados LGPD.
- Gestão administrativa de alunos (`/api/admin/students`): contadores de resumo, listagem paginada com busca/filtros, atualização cadastral, alteração de status, reavaliações físicas com histórico cronológico, anotações datadas de treino (`/training-notes`) e exclusão em cascata.
- Exportação de dossiê da anamnese em PDF (OpenPDF A4 com assinatura) e pacote estruturado em JSON para portabilidade LGPD (`/pdf`, `/export`).
- Suporte a múltiplos usuários e papéis (`ADMIN` e `INSTRUCTOR`) com gestão da equipe em `/api/admin/users`, bloqueio de contas inativas e controle de acesso por escopo JWT.
- Política de retenção e expurgo em lote para alunos inativos (`/api/admin/retention/preview` e `/execute`) e trilha de auditoria imutável (`/api/admin/audit-logs`).
- Fluxo completo de autenticação: login JWT HS256, troca de senha autenticada e recuperação/redefinição via token temporário SHA-256 (com envio via Resend ou log seguro em dev).
- Notificações automáticas assíncronas via Meta WhatsApp Cloud API (pós-commit) com fallback *dry-run*, enviando confirmação ao aluno e aviso de alertas de saúde ao estúdio sem expor detalhes clínicos.
- Logs estruturados JSON no perfil `prod` com correlação por `X-Request-Id` e integração condicional ao Sentry sanitizada contra vazamento de PII.

### Changed
- Migração gradual de `0.1.0-SNAPSHOT` para versionamento semântico `1.0.0`, alinhando `pom.xml`, `CHANGELOG.md` e releases via tag.

### Security
- Rate limiting por IP, bloqueio temporário de conta após falhas consecutivas de login (`423 Locked` com `Retry-After`), cabeçalhos HTTP endurecidos (CSP, HSTS, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`) e validação estrita de segredos em produção.

### Infrastructure & CI
- Migrações PostgreSQL gerenciadas via Flyway (`V1`–`V9`) com `ddl-auto: validate` e suíte de integração contra PostgreSQL 17 real via Testcontainers.
- Separação Surefire (`mvn test`) vs Failsafe (`mvn verify`) no Maven e pipeline GitHub Actions com `unit-tests`, `integration-tests`, scan Trivy (`security-audit`), deploy condicional no Render após CI verde e workflow automático de Release ao publicar tags `v*`.
