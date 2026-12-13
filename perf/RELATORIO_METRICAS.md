# Relatório de Métricas e Performance — LasanhaSpec

Registro comparativo da evolução de performance, escalabilidade e integridade sob concorrência do `car-service` em ambiente controlado e reprodutível.

---

## 1. Ambiente de Teste (Controlado)

- **Aplicação (`car-service`):** container Docker dedicado (`profile=perf`, `ddl-auto=validate`, `show-sql=false`, `LocalStorageService`) com limites rígidos de **`2 vCPU`**, **`1 GB RAM`** e Heap fixo **`-Xms512m -Xmx512m`** (HikariCP padrão `max=10`, Tomcat `max=200`).
- **Banco de Dados (`postgres-perf`):** PostgreSQL 15 isolado do ambiente de desenvolvimento (`lasanhaspec_perf`, porta `5434`, volume próprio), schema aplicado exclusivamente via Flyway (sem índices extras nas FKs) e extensão `pg_stat_statements` ativa (`track=all`).
- **Massa Sintética Reprodutível (`seed_small.sql` — distribuição Zipf, `setseed(0.42)`):**
  - `501` usuários (`500` `ROLE_USER` + `1` `ROLE_ADMIN`)
  - `100` modelos no catálogo
  - `2.000` veículos de usuários (`1.895` ativos / `1.610` elegíveis no Feed)
  - `340` problemas crônicos (`300` `APPROVED`, `24` `PENDING`, `10` `REJECTED`, `6` `IN_REVIEW`)
  - `30.000` votos · `20.000` comentários · `4.000` ocorrências · `4.244` imagens
  - Snapshot congelado `t=0` em `seed/dumps/baseline_small.dump` restaurado antes e depois de cada rodada.
- **Stack de Carga e Observabilidade:** `grafana/k6` (via Docker na rede interna do compose), Micrometer + Prometheus (scrape `5s`), `postgres-exporter` e Grafana com dashboard provisionado (`LasanhaSpec - V1 Baseline`).

---

## 2. Glossário Rápido

- **`p50 / p95 / p99`:** percentis de latência — tempo máximo abaixo do qual ficaram 50% (mediana), 95% e 99% das requisições.
- **`Req/s`:** vazão (throughput) — quantidade de requisições HTTP concluídas por segundo pelo sistema.
- **`HikariCP Pending`:** threads da aplicação aguardando na fila por uma conexão livre no pool JDBC (sinal direto de saturação do banco/pool).
- **`GC Pause`:** tempo em que a JVM congela threads da aplicação para coletar lixo na memória Heap.
- **`Seq Scan vs. Index Scan`:** leitura sequencial da tabela inteira no PostgreSQL versus busca direta por índice (excesso de `Seq Scan` indica falta de índice ou consultas N+1).

---

## 3. Tabela de Evolução (Antes vs. Depois)

| Rodada / Fase | Cenário | Throughput | p50 | p95 | p99 | Erro HTTP | Pico Seq Scans/s | Destaque / Integridade |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **Baseline V1** | Smoke Test (`3 VUs`, `45s`) | `4,34 req/s` | `108 ms` | `1,99 s` | `4,08 s` | `0,00%` | `2.210 /s` | `66.010` queries N+1 em `vehicle_images` (`93%` do tempo de DB) |
| **Baseline V1** | Concorrência de Votos (`50 VUs × 1`) | `21,40 req/s` | `1,16 s` *(voto)* | `1,28 s` *(voto)* | `1,28 s` *(voto)* | `0,00%` (`50×200`) | — | **46 lost updates em 50 votos (`92%` perdidos)**: coluna `334` vs. real `380` |
| **Baseline V1** | Carga Realista (`2→6→12 iters/s`, `2m`) | `6,42 req/s` (`0` dropped) | `55,06 ms` | `1,47 s` | `1,79 s` | `0,00%` | `7.440 /s` *(15s)* | `349.370` queries N+1 em `vehicle_images` (`1,48 bi` tuplas), Feed `p95 1,76 s`, Hikari `8/10`, GC max `127 ms` |
| *Otimização 1* | *Índices em FKs + Controle de Concorrência (Votos)* | *Pendente* | *—* | *—* | *—* | *—* | *—* | *Meta: 0 lost updates e eliminação de Seq Scans em FKs* |
| *Otimização 2* | *Remoção de N+1 + Paginação (Feed / Crônicos / Comentários)* | *Pendente* | *—* | *—* | *—* | *—* | *—* | *Meta: queda drástica em queries/req, payload e p95/p99* |
| *Otimização 3* | *Tuning JVM / Pool / Cache de Leitura (se necessário)* | *Pendente* | *—* | *—* | *—* | *—* | *—* | *Validação final sob carga alta e massa `seed_large`* |

---

## 4. Registro das Rodadas

### 4.1 Baseline V1 — Smoke Test (`perf/k6/smoke.js`)
- **Perfil:** `3 VUs` por `45s` com `sleep(1)` percorrendo leitura completa (Feed, Catálogo, Modelos com Crônicos, Detalhe do Modelo e Comentários).
- **Resultado k6:** `430/430` checks (`100%`), `0%` erro (`215` requests, `41` iterações, `44 MB` recebidos), `4,34 req/s`, `p50 = 108,77 ms`, `p95 = 1,99 s`, `p99 = 4,08 s`.
- **Latência p95 por endpoint (Prometheus):** `GET /user-vehicles/feed` (`2,816 s`), `GET /chronic-issues/{issueId}/comments` (`904 ms`), `GET /chronic-issues/models` (`669 ms`), `GET /chronic-issues/models/{id}` (`78 ms`), `GET /catalog/vehicles` (`66 ms`).
- **Causa raiz:** ausência de paginação no Feed (`1.610` veículos / `~1 MB` por resposta) combinada a N+1 em `vehicle_images` (`66.010` queries, `28.838 ms` totais) sem índice em `user_vehicle_id` (pico de `2.210 Seq Scans/s`), além de N+1 em `chronic_issues` (`2.583` calls) e na checagem de dono nos comentários (`2.367` calls).

### 4.2 Baseline V1 — Cenário A: Concorrência nos Votos (`perf/k6/vote-concurrency.js`)
- **Perfil:** `per-vu-iterations`, `50 VUs` × `1` iteração disparando simultaneamente `POST /chronic-issues/11/vote` (`{ "voteType": "USEFUL" }`) com 50 usuários do seed sem voto prévio no issue `11` (`APPROVED`).
- **Resultado k6:** `50/50` checks (`100%`), distribuição HTTP **`50` `2xx` / `0` `4xx` / `0` `5xx`**. Latência do endpoint de voto: `p50 = 1,16 s`, `p95 = 1,28 s`, `p99 = 1,28 s` (latência global com logins do `setup()`: `p50 = 553 ms`, `p95 = 1,27 s`, `p99 = 1,28 s`).
- **Integridade dos votos (`issue_id = 11`):**
  - Estado inicial (`t=0`): `chronic_issues.useful_votes = 330` | `COUNT(*) issue_votes (USEFUL) = 330`.
  - Estado final: `chronic_issues.useful_votes = 334` (`+4`) | `COUNT(*) issue_votes (USEFUL) = 380` (`+50`).
  - **Resultado:** **`46` lost updates (`92%` dos incrementos perdidos silenciosamente)** sem nenhum erro HTTP reportado ao cliente.
- **Causa raiz:** padrão *read-modify-write* em `IssueVoteService.vote()` sem lock otimista (`@Version`) nem incremento atômico em SQL (`UPDATE chronic_issues SET useful_votes = useful_votes + 1`), somado à fila no pool de `10` conexões HikariCP sob 50 escritas simultâneas.

### 4.3 Baseline V1 — Cenário B: Carga Realista em Modelo Aberto (`perf/k6/realistic-load.js`)
- **Perfil:** `ramping-arrival-rate` (`preAllocatedVUs: 20`, `maxVUs: 50`) em 3 degraus (`30s @ 2 iters/s` → `45s @ 6 iters/s` → `45s @ 12 iters/s`), distribuído em `35%` Feed, `25%` Catálogo, `20%` Modelos com Crônicos + Detalhe e `20%` Comentários.
- **Resultado k6:** `1.540/1.540` checks (`100%`), `0%` erro (`791` requests, `644` iterações completas, `0` `dropped_iterations`, `226 MB` recebidos / `1,8 MB/s`), throughput `6,42 req/s`, `p50 = 55,06 ms`, `p95 = 1,47 s`, `p99 = 1,79 s` (`max = 3,84 s`).
- **Métricas por endpoint (k6 / Prometheus p95):**
  - `GET /user-vehicles/feed` (35%): k6 `p50 1,12 s` / `p95 1,72 s` / `p99 1,88 s` · Prometheus `p95 1,759 s`
  - `GET /chronic-issues/{issueId}/comments` (20%): k6 `p50 34,1 ms` / `p95 277 ms` / `p99 1,66 s` (`max 3,84 s`) · Prometheus `p95 293 ms`
  - `GET /chronic-issues/models` (20%): k6 `p50 81,7 ms` / `p95 151,6 ms` / `p99 189 ms` · Prometheus `p95 148 ms`
  - `GET /chronic-issues/models/{id}` (20%): k6 `p50 9,6 ms` / `p95 20,8 ms` / `p99 49,6 ms` · Prometheus `p95 18 ms`
  - `GET /catalog/vehicles` (25%): k6 `p50 8,7 ms` / `p95 18,7 ms` / `p99 52,8 ms` · Prometheus `p95 14 ms`
- **Infraestrutura (Prometheus):** `HikariCP Active` pico `8/10` (`Pending` pico `0`, `0` timeouts), `Tomcat Busy` pico `10` threads, `GC Pause` pico `127 ms` (`~30` pausas, Heap pico `184 MB`), `Seq Scans/s` pico **`7.440 /s`** (`6.487 /s` em janela de 30s) vs. `Index Scans/s` pico `225 /s`, Cache Hit Ratio mínimo `99,96%`.
- **Top 5 `pg_stat_statements` e causa raiz:**
  1. `vehicle_images` (`where user_vehicle_id=$1`): `349.370` calls · `124.647,68 ms` (`0,36 ms` média) — **~94% do tempo total de banco** e `1,48 bilhão` de tuplas lidas em Seq Scan (`0` Index Scans).
  2. `user_vehicles` (query do Feed sem paginação): `217` calls · `3.399,83 ms` (`15,67 ms` média) · `349.370` rows retornadas.
  3. `user_vehicles` join `vehicle_models` (checagem N+1 de dono por comentário): `11.924` calls · `2.406,38 ms` (`0,20 ms` média).
  4. `chronic_issues` (N+1 por modelo em `/chronic-issues/models`): `7.938` calls · `1.411,09 ms` (`0,18 ms` média).
  5. `comments` join `chronic_issues` (sem paginação nem índice em `issue_id`): `136` calls · `406,94 ms` (`2,99 ms` média) · `11.924` rows.
