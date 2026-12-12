# Seed Sintético e Reprodutível — LasanhaSpec (`lasanhaspec_perf`)

Este diretório contém os scripts SQL set-based e determinísticos (`setseed(0.42)`) para popular o banco descartável **`lasanhaspec_perf`** com distribuição realista (concentração 80/20 via função `seed_zipf`), voltado para testes de carga (k6) e análise de observabilidade (Micrometer / Prometheus / Grafana).

---

## 🔒 Regras de Segurança Embutidas

1. **Banco exclusivo de testes**: Todos os scripts que escrevem ou limpam dados (`seed_small.sql`, `seed_large.sql`, `seed_core.sql`, `reset.sql`) possuem trava obrigatória no início:
   ```sql
   DO $$ BEGIN IF current_database() <> 'lasanhaspec_perf' THEN
   RAISE EXCEPTION 'Seed so roda no banco lasanhaspec_perf (atual: %)', current_database();
   END IF; END $$;
   ```
   Se executados acidentalmente no banco `lasanhaspec`, abortam imediatamente sem tocar em nenhuma tabela.
2. **Sem índices extras**: Nenhum índice adicional é criado além do schema original das migrations Flyway (`V1`, `V2`, `V3`), preservando o comportamento baseline para medição antes de otimizações.
3. **Isolamento de chamadas externas**:
   - `vehicle_models.fipe_*_code` = `NULL` (evita tráfego externo para FIPE/market-service).
   - `vehicle_images.image_url` usa o domínio reservado RFC 2606 `https://seed.invalid/...` (evita requisições externas/S3).
4. **Credenciais de teste padrão**:
   - Usuários: `seed_user_1@loadtest.local` até `seed_user_<N>@loadtest.local` (`ROLE_USER`)
   - Admin: `seed_admin@loadtest.local` (`ROLE_ADMIN`)
   - Senha de todos (BCrypt): `Senha@12345`

---

## 📊 Perfis de Carga

| Parâmetro | `seed_small.sql` (Pequeno) | `seed_large.sql` (Grande 10x) | Observações |
| :--- | :---: | :---: | :--- |
| `seed.n_users` | 500 (+1 admin) | 5.000 (+1 admin) | `ROLE_USER` + 1 `ROLE_ADMIN` |
| `seed.n_models` | 100 | 300 | 40 carros-base reais expandidos (2005–2024) |
| `seed.n_issues_approved` | 300 | 3.000 | `APPROVED` (concentrados em <= 75% dos modelos) |
| `seed.n_issues_other` | 40 | 400 | 60% `PENDING`, 25% `REJECTED`, 15% `IN_REVIEW` |
| `seed.n_vehicles` | 2.000 | 20.000 | 1 a 5 veículos por usuário (máx. 5) |
| `seed.n_comments` | 20.000 | 200.000 | Só em `APPROVED` (70% raiz / 30% replies no mesmo issue) |
| `seed.n_votes` | 30.000 | 300.000 | Só em `APPROVED` (75% `USEFUL` / 25% `NOT_USEFUL`) |
| `seed.n_occurrences` | 4.000 | 40.000 | Só em `APPROVED` e veículo do mesmo modelo do issue |

---

## 🚀 Workflow Passo a Passo (PowerShell / Windows)

Execute os comandos abaixo a partir da **raiz do repositório (`LasanhaSpec`)**:

### 1) Subir o container isolado `postgres-perf` e habilitar `pg_stat_statements`

O banco de performance roda em um container e volume dedicados (`lasanhaspec-postgres-perf`, porta `5434`, volume `postgres_perf_data`), totalmente isolado do banco de desenvolvimento (`lasanhaspec-postgres-1`, porta `5433`):

```powershell
# Sobe apenas o Postgres de performance (com shared_preload_libraries=pg_stat_statements)
docker compose -f docker-compose.perf.yml up -d postgres-perf

# Cria a extensao pg_stat_statements no banco lasanhaspec_perf
'CREATE EXTENSION IF NOT EXISTS pg_stat_statements;' | docker exec -i lasanhaspec-postgres-perf sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d lasanhaspec_perf'
```

### 2) Aplicar as migrations Flyway em `lasanhaspec_perf` (`ddl-auto: validate`)

Com `docker-compose.perf.yml` (via Docker) ou rodando o `car-service` localmente apontando para `localhost:5434/lasanhaspec_perf` com `--spring.jpa.hibernate.ddl-auto=validate`:

```powershell
# Opcao Docker: sobe o car-service apontando para postgres-perf (aplica V1, V2 e V3 via Flyway)
docker compose -f docker-compose.yml -f docker-compose.perf.yml up -d car-service
docker compose ps
docker compose stop car-service
```

### 3) Copiar os scripts de `seed/` para o container e rodar o `seed_small.sql` (ou `seed_large.sql`)

```powershell
# Copia os scripts SQL para /tmp/seed dentro do container postgres-perf
docker cp ./seed lasanhaspec-postgres-perf:/tmp/seed

# Executa o perfil pequeno (meta < 15s)
docker exec -i lasanhaspec-postgres-perf sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d lasanhaspec_perf -f /tmp/seed/seed_small.sql'

# (Opcional) Para limpar e rodar o perfil grande (meta < 3 min):
# docker exec -i lasanhaspec-postgres-perf sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d lasanhaspec_perf -f /tmp/seed/reset.sql'
# docker exec -i lasanhaspec-postgres-perf sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d lasanhaspec_perf -f /tmp/seed/seed_large.sql'
```

### 4) Rodar a validação e conferir o relatório (`validate.sql`)

```powershell
docker exec -i lasanhaspec-postgres-perf sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d lasanhaspec_perf -f /tmp/seed/validate.sql'
```
> Todas as queries da **Seção 1 (Checagens de Consistência)** devem retornar `(0 rows)`.

### 5) Gerar snapshot de baseline (`pg_dump`) e restaurar (`pg_restore`) entre baterias do k6

`seed/dumps/` e `*.dump` já estão no `.gitignore` para não versionar binários de banco.

Gerar o arquivo `seed/dumps/baseline_small.dump`:
```powershell
New-Item -ItemType Directory -Force -Path "seed\dumps" | Out-Null
docker exec lasanhaspec-postgres-perf sh -c 'pg_dump -Fc -U "$POSTGRES_USER" -d lasanhaspec_perf -f /tmp/baseline_small.dump'
docker cp lasanhaspec-postgres-perf:/tmp/baseline_small.dump ./seed/dumps/baseline_small.dump
docker exec lasanhaspec-postgres-perf rm -f /tmp/baseline_small.dump
```

Restaurar rapidamente o baseline (`t=0`) antes de cada rodada de teste de carga (com `car-service` parado) e zerar os contadores do `pg_stat_statements`:
```powershell
docker cp ./seed/dumps/baseline_small.dump lasanhaspec-postgres-perf:/tmp/baseline_small.dump
docker exec -i lasanhaspec-postgres-perf sh -c 'pg_restore --clean --if-exists --no-owner -U "$POSTGRES_USER" -d lasanhaspec_perf /tmp/baseline_small.dump'
docker exec lasanhaspec-postgres-perf rm -f /tmp/baseline_small.dump
'SELECT pg_stat_statements_reset();' | docker exec -i lasanhaspec-postgres-perf sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d lasanhaspec_perf'
```