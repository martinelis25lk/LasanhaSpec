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
| **Otimização #01** | Concorrência de Votos (`50 VUs × 1`) | `20,22 req/s` | `1,12 s` *(voto)* | `1,33 s` *(voto)* | `1,34 s` *(voto)* | `0,00%` (`50×200`) | — | **0 lost updates em 50 votos (`100%` íntegro)**: coluna `380` vs. real `380` *(46→0)* |
| **Otimização #01** | Carga Realista (`2→6→12 iters/s`, `2m`) | `6,55 req/s` (`0` dropped) | `39,12 ms` (`-29%`) | `431 ms` (`-71%`) | `698 ms` (`-61%`) | `0,00%` | `743 /s` (`-90%`) | `vehicle_images` DB time `-96,7%` (`124,6 s→4,1 s`), `6.734 Index Scans/s`, Feed `p95 564 ms`, Hikari `4/10` |
| **Otimização #02** | Concorrência de Votos **a frio** (`50 VUs × 1`) | `16,81 req/s` | `1,25 s` *(voto)* | `1,56 s` *(voto)* | `1,56 s` *(voto)* | `0,00%` (`50×200`) | — | **0 lost updates (`380/380`) + 0 erros em cold-start** (`JwtParser` cacheado em `JwtService`) |
| **Otimização #02** | Carga Realista (`2→6→12 iters/s`, `2m`) | `6,61 req/s` (`0` dropped) | `11,98 ms` (`-78%`) | `26,04 ms` (`-98,2%`) | `78,22 ms` (`-95,6%`) | `0,00%` | `32,4 /s` (`-99,6%`) | **`3.142` queries totais (`-99,2%`), `1,02 s` DB total, `16 MB` tráfego (`-92,9%`), Feed `p95 23 ms`, Hikari `1/10`, `0` `HHH90003004`** |
| **Otimização #02** | **Stress Test (`20→250 iters/s`, `3m`, 90/10)** | **`271 req/s`** *(pico)* | **`7,73 ms`** | **`24,79 ms`** | **`74,30 ms`** | **`0,00%`** | `643 /s` *(`31k` idx/s)* | **`0` dropped, `0` erros em `22.611` reqs, `HikariCP Pending = 0`, `CPU = 80,9%` → `~2.710` usuários simultâneos (`10s`/req)** |
| **Otimização #02** | **Sonda de Ruptura (`250→550 iters/s`, `2m`)** | `153–184 req/s` *(thrash)* | `1,41 s` | `3,38 s` | `4,48 s` | `0,00%` | `275 /s` | **Breakpoint `> 270–290 req/s`**: **CPU JVM bate `100%` primeiro**, cascata em Hikari (`10/10` + `189` pending) e Tomcat (`200/200`), `26,8k` dropped |
| *Otimização 3* | *Cache de leitura / `open-in-view=false` / `seed_large`* | *Pendente* | *—* | *—* | *—* | *—* | *—* | *Opcional se demanda superar `~270 req/s` em 1 réplica `2 vCPU`* |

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

### 4.4 Otimização #01 — Índices B-Tree em FKs (`V4`) + Updates Atômicos em Votos
- **Escopo isolado:** migration `V4__add_fk_indexes.sql` (15 índices B-Tree sem duplicar `uk_issue_vote_user` nem `uk_issue_occurrence_vehicle`, cujo prefixo esquerdo já cobre `issue_id`) + remoção de *read-modify-write* em `IssueVoteService` / `ChronicIssueRepository` via `@Modifying` SQL atômico com tratamento de `DataIntegrityViolationException` e atualização condicional em `issue_votes`. N+1 e paginação mantidos intactos.
- **Cenário A — Concorrência nos Votos (`50 VUs × 1`, `issue_id = 11`):**
  - Resultado k6: `50/50` checks (`100%`), **`50` × `2xx` / `0` × `4xx` / `0` × `5xx`**, latência do voto `p50 = 1,12 s`, `p95 = 1,33 s`, `p99 = 1,34 s` (global com logins: `p50 = 410,6 ms`, `p95 = 1,33 s`, `p99 = 1,34 s`).
  - **Integridade:** `chronic_issues.useful_votes` foi de `330 → 380` vs. `COUNT(*) issue_votes = 380` — **`0` lost updates** (antes: `46` perdidos / `92%`).
  - *Achado lateral (cold-start):* na primeira execução logo após boot frio, 1 de 50 threads disparou `NoSuchElementException` em `jjwt 0.12.3` (`DefaultJwtParserBuilder.build()` / `ServiceLoader` não thread-safe antes de chegar ao `IssueVoteService`, com `379/379` íntegros nos 49 que entraram). Recomenda-se cachear `JwtParser` como singleton em `JwtService` em rodada futura.
- **Cenário B — Carga Realista (`2→6→12 iters/s`, `2m`, `V4` + `ANALYZE`):**
  - Resultado k6: `1.564/1.564` checks (`100%`), `0%` erro (`803` requests, `645` iterações, `0` `dropped_iterations`, pico `5` VUs ativos contra `13` no Baseline), throughput `6,55 req/s`, **`p50 = 39,12 ms` (`-28,9%`)**, **`p95 = 431,21 ms` (`-70,7%`)**, **`p99 = 698,22 ms` (`-61,0%`)**.
  - **Métricas por endpoint (k6 / Prometheus p95):**
    - `GET /user-vehicles/feed` (35%): k6 `p50 340 ms` / `p95 568 ms` / `p99 898 ms` · Prometheus `p95 564 ms` *(antes `1,759 s`, `-67,9%`)*
    - `GET /chronic-issues/{issueId}/comments` (20%): k6 `p50 24,2 ms` / `p95 214 ms` / `p99 987 ms` *(max `2,18 s`)* · Prometheus `p95 218 ms` *(antes `293 ms`, `-25,6%`)*
    - `GET /chronic-issues/models` (20%): k6 `p50 54,3 ms` / `p95 122 ms` / `p99 246 ms` · Prometheus `p95 135 ms` *(antes `148 ms`, `-8,8%`)*
    - `GET /chronic-issues/models/{id}` (20%): k6 `p50 7,8 ms` / `p95 15,7 ms` / `p99 51,7 ms` · Prometheus `p95 14 ms` *(antes `18 ms`)*
    - `GET /catalog/vehicles` (25%): k6 `p50 7,1 ms` / `p95 14,0 ms` / `p99 23,7 ms` · Prometheus `p95 12 ms` *(antes `14 ms`)*
  - **Infraestrutura (Prometheus):** `HikariCP Active` pico `4/10` *(`-50%`, `Pending` `0`)*, `Tomcat Busy` pico `5` *(`-50%`)*, `GC Pause` max `125 ms` (taxa pico `6,2 ms/s`, `-79,7%`, Heap pico `178 MB`), **`Seq Scans/s` pico `743 /s` (`-90,0%`)** vs. **`Index Scans/s` pico `6.734 /s` (`+2.893%`)**, Cache Hit Ratio mín. `99,98%`.
  - **Top 5 `pg_stat_statements` e próximo gargalo:**
    1. `vehicle_images` (`where user_vehicle_id=$1`): `347.760` calls · **`4.142,83 ms`** (`0,01 ms` média — queda de **`-96,7%`** sobre `124.648 ms`; `347.814` Index Scans).
    2. `user_vehicles` (Feed sem paginação): `216` calls · `2.786,58 ms` (`12,90 ms` média) · `347.760` rows.
    3. `chronic_issues` (N+1 por modelo): `8.631` calls · `636,73 ms` (`0,07 ms` média — `-54,9%`; `9.162` Index Scans).
    4. `user_vehicles` + `vehicle_models` (N+1 de dono nos comentários): `11.199` calls · **`153,03 ms`** (`0,01 ms` média — `-93,6%`; `11.361` Index Scans).
    5. `vehicle_models` (listagem `/chronic-issues/models`): `137` calls · `102,21 ms` (`0,75 ms` média) · `comments` saiu do Top 5 (`125` Index Scans).
    - **Diagnóstico para Otimização #02:** o tempo no PostgreSQL despencou `~30×`, mas o Feed ainda leva `p95 = 564 ms` devido aos `1.610` round-trips JDBC/req (N+1) e serialização de `~1 MB/req` sem paginação (`225 MB` trafegados em 2 min).

### 4.5 Otimização #02 — Remoção dos 3 N+1 + Paginação no Feed + Fix `JwtParser`
- **Escopo:**
  1. **Feed (`GET /user-vehicles/feed`):** paginação real em SQL (`Pageable`, default `size=20`, `ORDER BY id DESC`) com hidratação em 2 passos (`Page<UserVehicle>` via `EXISTS` sem `JOIN FETCH` de coleção + 1 query em lote `findByUserVehicleIdIn(:ids)`) — **zero warnings `HHH90003004`**; frontend (`FeedPage.tsx` / `vehicleApi.ts`) atualizado com controles de paginação.
  2. **Comentários (`GET /chronic-issues/{issueId}/comments`):** `JOIN FETCH` de `user`/`parentComment` + 1 query em lote `findOwnerUserIdsByVehicleCatalogModelIdAndUserIdIn` substituindo o N+1 1:1 de posse.
  3. **Modelos com Crônicos (`GET /chronic-issues/models`):** substituído loop de 62+ queries por 1 única query `findByStatusWithVehicleCatalogModel(APPROVED)` agrupada em memória.
  4. **Fix `JwtService`:** `JwtParser` cacheado como campo `final` thread-safe no construtor, eliminando a `NoSuchElementException` de cold-start no `ServiceLoader` do `jjwt 0.12.3`.
- **Cenário A a frio — Concorrência nos Votos (`50 VUs × 1`, sem warmup, `issue_id = 11`):**
  - Resultado k6: `50/50` checks (`100%`), **`50` × `2xx` / `0` × `4xx` / `0` × `5xx`**, latência do voto `p50 = 1,25 s`, `p95 = 1,56 s`, `p99 = 1,56 s`.
  - **Integridade e estabilidade:** `chronic_issues.useful_votes = 380` vs. `COUNT(*) issue_votes = 380` (**`0` lost updates**) e **`0` erros / `NoSuchElementException`** nos logs do `car-service`.
- **Cenário B — Carga Realista (`2→6→12 iters/s`, `2m`, `V4` + `ANALYZE`):**
  - Resultado k6: `1.578/1.578` checks (`100%`), `0%` erro (`810` requests, `645` iterações, `0` `dropped_iterations`, pico de apenas **`1` VU ativo** contra `13` no Baseline), throughput `6,61 req/s`, tráfego reduzido de `226 MB` para **`16 MB` (`-92,9%`)**.
  - Latência global k6: **`p50 = 11,98 ms` (`-78,2%`)**, **`p95 = 26,04 ms` (`-98,2%` — `56×` mais rápido)**, **`p99 = 78,22 ms` (`-95,6%`; `46,73 ms` nas iterações de leitura)**.
  - **Métricas por endpoint (k6 / Prometheus p95):**
    - `GET /user-vehicles/feed` (35%): k6 `p50 14,0 ms` / `p95 24,6 ms` / `p99 28,5 ms` · Prometheus **`p95 23 ms`** *(Baseline `1,759 s` → **`-98,7%` / `76×` mais rápido**)*
    - `GET /chronic-issues/{issueId}/comments` (20%): k6 `p50 13,2 ms` / `p95 29,4 ms` / `p99 50,3 ms` *(max `54 ms`)* · Prometheus **`p95 30 ms`** *(Baseline `293 ms` / p99 `1,66 s` → **`-89,8%` p95 / `-97,0%` p99**)*
    - `GET /chronic-issues/models` (20%): k6 `p50 10,8 ms` / `p95 18,5 ms` / `p99 25,2 ms` · Prometheus **`p95 17 ms`** *(Baseline `148 ms` → **`-88,5%`**)*
    - `GET /chronic-issues/models/{id}` (20%): k6 `p50 9,6 ms` / `p95 16,6 ms` / `p99 22,0 ms` · Prometheus `p95 16 ms`
    - `GET /catalog/vehicles` (25%): k6 `p50 7,7 ms` / `p95 14,7 ms` / `p99 18,0 ms` · Prometheus `p95 13 ms`
  - **Infraestrutura (Prometheus):** `HikariCP Active` pico **`1/10`** *(`-87,5%`, `Pending 0`)*, `Tomcat Busy` pico **`2`** threads *(`-80%`)*, `GC Pause` caiu para `~4` pausas (`0,8 ms/s` pico, `-97,4%`, Heap pico `174 MB`), **`Seq Scans/s` pico `32,4 /s` (`-99,6%`)** vs. `Index Scans/s` pico `324,4 /s`, Cache Hit Ratio mín. `99,97%`.
  - **Top 5 `pg_stat_statements` (total geral caiu de `~370k` para `3.142` queries [`-99,2%`] e tempo total de DB de `~131 s` para `1,02 s` [`-99,2%`]):**
    1. `chronic_issues` + `vehicle_models` (`JOIN FETCH` `/chronic-issues/models`): `144` calls · `320,40 ms` (`2,23 ms` média).
    2. `user_vehicles` `COUNT(*)` (paginação do Feed): `218` calls · `301,28 ms` (`1,38 ms` média).
    3. `comments` + `users` + `parentComment` (`JOIN FETCH`): `128` calls · `137,60 ms` (`1,08 ms` média).
    4. `vehicle_images` (`WHERE user_vehicle_id IN (...)` em lote): `218` calls · **`105,46 ms`** (`0,48 ms` média — contra `349.370` calls / `124.648 ms` no Baseline).
    5. `users` (lookup do usuário autenticado pelo `JwtAuthFilter`/serviços): `1.321` calls · `44,20 ms` (`0,03 ms` média).

---

## 5. Stress Test & Capacidade Real (Capacity Planning)

- **Script:** `perf/k6/stress.js` (`ramping-arrival-rate`, `preAllocatedVUs: 50`, `maxVUs: 250`, `gracefulStop: 15s`, sem `abortOnFail`) com mix realista **90% leitura / 10% escrita** (`35%` Feed páginas `0..5`, `20%` Catálogo, `15%` Modelos Crônicos + Detalhe, `20%` Comentários populares/médios, `10%` Votos distribuídos em 40 issues `APPROVED` sem colisões artificiais).
- **Resumo k6 (rampa `20 → 250 iters/s`, `3 min`):** `43.126/43.126` checks (`100%`), **`0,00%` erro HTTP (`0 / 22.611`)**, **`0` `dropped_iterations`**, `19.649` iterações completas, pico `13/50` VUs ativos, `718 MB` trafegados, latência global **`p50 = 7,73 ms` · `p95 = 24,79 ms` · `p99 = 74,30 ms`**.
  - **k6 p95 por rota:** Catálogo `10,4 ms` · Detalhe Modelo `10,8 ms` · Modelos Crônicos `18,9 ms` · Feed `20,3 ms` · Voto `30,8 ms` · Comentários `46,2 ms`.

### 5.1 Curva Degrau a Degrau (Prometheus `/api/v1/query_range`, `step=15s`)

| Degrau (alvo) | Janela | `req/s` entregue | Erro HTTP | `p50` | `p95` | `p99` | CPU JVM | Hikari (`Act/Pend`) | Tomcat Busy | Heap | GC (`ms/s`) | Seq / Index Scans/s |
| :--- | :---: | ---: | :---: | ---: | ---: | ---: | ---: | :---: | :---: | ---: | ---: | ---: |
| **1. 20 iters/s** | `0–30s` | `23,2 /s` | `0%` | `11,2 ms` | `20,2 ms` *(warmup `310 ms`)* | `48,5 ms` | `22,0%` | `0 / 0` | `1` | `170 MB` | `0,7` | `50` / `1.352` |
| **2. 50 iters/s** | `30–60s` | `47,4 /s` | `0%` | `9,1 ms` | `15,1 ms` | `25,9 ms` | `35,6%` | `1 / 0` | `1` | `139 MB` | `2,0` | `124` / `6.177` |
| **3. 100 iters/s** | `60–90s` | `99,8 /s` | `0%` | `7,1 ms` | `11,4 ms` | `28,0 ms` | `34–50%` | `1 / 0` | `2` | `115 MB` | `1,6` | `244` / `11.841` |
| **4. 150 iters/s** | `90–120s` | `157,6 /s` | `0%` | `6,6 ms` | `13,1 ms` | `41,5 ms` | `52–57%` | `1 / 0` | `3` | `169 MB` | `2,9` | `380` / `18.676` |
| **5. 200 iters/s** | `120–150s` | `213,3 /s` | `0%` | `6,6 ms` | `12,5 ms` | `32,5 ms` | `62–69%` | `3 / 0` | `5` | `55–66 MB` | `4,5` | `530` / `27.001` |
| **6. 250 iters/s** | `150–180s` | **`271,2 /s`** | **`0%`** | **`6,8 ms`** | **`14,7–25,6 ms`** | **`32,3–77,2 ms`** | **`77–80,9%`** | **`4 / 0`** | **`5`** | `115–125 MB` | `4,9–5,5` | `643` / `31.093` |
| **Sonda Ruptura** *(250→550)* | `STRESS_MODE=breakpoint` | `125→184 /s` *(retrógrada)* | `0%` | `1,1–1,5 s` | **`2,7–3,6 s`** | `3,6–5,0 s` | **`100,0%`** | **`10 / 189`** | **`200 / 200`** | `109–236 MB` | `19–36` | `275` / `14k` |

- **Top 5 `pg_stat_statements` na rampa `20→250 iters/s` (`91.728` queries totais · `36,91 s` de tempo total em 3 min):**
  1. `user_vehicles` `COUNT(*)` (paginação Feed): `6.876` calls · `10.757 ms` (`1,56 ms` média).
  2. `comments` + `users` + `parentComment` (`JOIN FETCH`): `3.942` calls · `9.738 ms` (`2,47 ms` média · `1,13M` rows).
  3. `chronic_issues` + `vehicle_models` (`JOIN FETCH`): `2.912` calls · `7.134 ms` (`2,45 ms` média · `873k` rows).
  4. `vehicle_images` (`WHERE user_vehicle_id IN (...)`): `6.876` calls · `3.624 ms` (`0,53 ms` média).
  5. `user_vehicles` página de 20 itens (`LIMIT/OFFSET`): `6.876` calls · `1.402 ms` (`0,20 ms` média).

### 5.2 Marcos Objetivos (Teto Saudável vs. Breakpoint)

1. **Teto Saudável (SLA):**
   - **`p95 < 100 ms` (sensação instantânea):** **`271 req/s`** (`250 iters/s`) sustentados com `0%` erro, `0` `dropped_iterations`, `HikariCP Pending = 0` e `p95 = 14,7–25,6 ms` (`CPU = 80,9%`).
   - **`p95 < 250 ms` (margem operacional recomendada):** **`~240–270 req/s`** (mantendo ~20% de folga de CPU para absorver micro-picos e pausas de GC sem disparar fila).
2. **Ponto de Ruptura (*Breakpoint*) e Primeiro Recurso a Saturar:**
   - **Breakpoint:** acima de **`~270–290 req/s`** (ou rajada súbita direta em `250 iters/s ≈ 287 req/s`).
   - **Recurso que saturou primeiro:** **CPU da JVM (`2 vCPU`) atingiu `100,0%`**, desencadeando cascata no **HikariCP (`10/10` active + pico `189` pending)** e **Tomcat (`200/200` busy threads)** — gerando `26.853` `dropped_iterations`, latência `p95` em `3,38 s` e vazão retrógrada (`~153–184 req/s`), enquanto o PostgreSQL manteve cache hit `>99,9%` e `0` erros HTTP `5xx`.

### 5.3 Tradução para o Mundo Real (*Capacity Planning*)

Usando `Usuários simultâneos ≈ req/s × think_time` para 1 única réplica do `car-service` (`2 vCPU / 1 GB RAM / Heap 512 MB`):

| Perfil de Uso | `think_time` | Teto Comprovado (`271 req/s`, CPU ~81%) | Margem Operacional Segura (`240 req/s`, CPU ~75%) |
| :--- | :---: | :---: | :---: |
| **Navegação intensa** *(rolagem rápida / múltiplos cliques)* | `5 s / req` | **`~1.355` usuários simultâneos** | `~1.200` usuários simultâneos |
| **Navegação normal** *(uso típico SaaS)* | `10 s / req` | **`~2.710` usuários simultâneos** | `~2.400` usuários simultâneos |
| **Leitura calma** *(leitura de crônicos e comentários)* | `15 s / req` | **`~4.065` usuários simultâneos** | `~3.600` usuários simultâneos |
