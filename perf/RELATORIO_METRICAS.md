# Estudo de Engenharia de Performance e Otimização — LasanhaSpec (`car-service`)

- **Período do Estudo:** Dezembro de 2026
- **Repositório:** https://github.com/martinelis25lk/LasanhaSpec
- **Stack:** Java 17/21 · Spring Boot 3 · JPA/Hibernate · PostgreSQL 15 · Flyway · React/TypeScript · k6 · Prometheus · Grafana · Jenkins (JCasC)
- **Versão LaTeX:** [perf/RELATORIO_METRICAS.tex](RELATORIO_METRICAS.tex)

---

## 1. Resumo Executivo

O objetivo deste estudo foi retirar o **LasanhaSpec** do cenário enganoso de desenvolvimento (banco quase vazio e acesso individual) e submetê-lo a um laboratório controlado de engenharia de performance: formular hipóteses explícitas, medir um **Baseline** realista, aplicar otimizações **isoladas por camada**, automatizar um *Performance Gate* no CI e estimar a capacidade operacional em usuários simultâneos (*Capacity Planning*).

Mantendo exatamente os mesmos limites de hardware para a aplicação (**2 vCPU**, **1 GB de RAM** e **512 MB de Heap**), o `car-service` apresentou os seguintes resultados na mesma carga realista de 2 minutos:

- **Integridade sob concorrência:** perda silenciosa de votos (*lost updates* retornando `HTTP 200`) reduzida de **92%** (`46/50`) para **0%** (`380/380`).
- **Latência global (`p95`):** reduzida de **1,47 s** para **26,04 ms** (**56× mais rápida** / `−98,2%`).
- **Latência do Feed (`p95`):** reduzida de **1,76 s** para **23 ms** (**76× mais rápida** / `−98,7%`).
- **Cauda longa nos Comentários (`p99` Zipf):** reduzida de **1,66 s** para **50,3 ms** (`−97,0%`).
- **Carga no PostgreSQL (em 2 minutos):** consultas reduzidas de **~370.000** para **3.142** (`−99,2%`), tempo total trabalhado pelo banco de **~131 s** para **1,02 s** (**128× menos carga**) e `Seq Scans/s` de **7.440 /s** para **32,4 /s** (`−99,6%`).
- **Tráfego de rede e recursos:** volume transferido em 2 min caiu de **226 MB** para **16 MB** (`−92,9%`), conexões ativas no HikariCP de **8/10** para **1/10** e threads ocupadas no Tomcat de **10** para **2**.
- **Capacidade estimada (pós-otimização):** em stress test, 1 única réplica sustentou teto de **271 req/s** com **0% de erros `5xx`** e **`p95` = 24,79 ms** (CPU ~81%). Adotando margem operacional conservadora de **200–210 req/s** (`22–26%` abaixo do teto medido de `271 req/s`, preservando `31–38%` de folga de CPU), estima-se suporte a **~2.000–2.100 usuários simultâneos** com `think_time = 10 s/req`.

---

## 2. Hipóteses Investigadas e Ambiente Experimental

### 2.1 Hipóteses do Escopo

A partir de revisão estática de código e schema, quatro hipóteses nortearam o plano de testes:

- **H1 (Leitura e Banco — Validada e Corrigida):** ausência de índices nas FKs, consultas N+1 no Hibernate e ausência de paginação no Feed saturariam o PostgreSQL e a rede sob volume realista.
- **H2 (Concorrência em Escrita — Validada e Corrigida):** atualizações de contadores via *read-modify-write* em memória causariam perda silenciosa de votos (*lost updates*) sem retornar erro HTTP.
- **H3 (I/O Externo Bloqueante — Escopo Futuro):** chamadas síncronas (`WebClient.block()`) do `market-service` à API externa FIPE podem esgotar threads do Tomcat caso o terceiro degrade.
- **H4 (Overhead de Cliente — Escopo Futuro):** chamadas redundantes do frontend ao catálogo e comportamento de cache em autenticação podem inflar o tráfego desnecessariamente.

### 2.2 Laboratório Controlado e Massa de Dados

Toda a infraestrutura de teste é reproduzível via `docker-compose.perf.yml`:

- **Aplicação (`car-service`):** container travado em **2 vCPU**, **1 GB RAM**, Heap fixo `-Xms512m -Xmx512m`, `profile=perf`, `ddl-auto=validate`, `show-sql=false`, HikariCP (`max=10`) e Tomcat (`max=200` threads).
- **Banco de Dados (`postgres-perf`):** PostgreSQL 15 dedicado (`lasanhaspec_perf`, porta `5434`), schema aplicado via Flyway e extensão `pg_stat_statements` ativa (`track=all`).
- **Massa Sintética Zipf (`seed_small.sql`):** gerada com semente determinística (`setseed(0.42)`) seguindo **distribuição Zipf** para concentrar acessos em itens populares: **501 usuários**, **100 modelos**, **2.000 veículos** (`1.610` elegíveis no Feed), **340 problemas crônicos** (`300` `APPROVED`), **30.000 votos**, **20.000 comentários**, **4.000 ocorrências** e **4.244 imagens** (~11 MB totais em disco com índices).
- **Protocolo de Reset (`t=0`):** snapshot congelado em `seed/dumps/baseline_small.dump` restaurado antes e depois de cada bateria, seguido de `ANALYZE;` e `pg_stat_statements_reset()`.
- **Carga e Observabilidade:** `grafana/k6` na rede Docker interna, Micrometer/Actuator, Prometheus (`scrape=5s`), `postgres-exporter` e dashboard provisionado no Grafana.

---

## 3. Quadro Comparativo de Evolução

| Rodada | Cenário k6 | Vazão | p50 | p95 | p99 | Seq/s | Destaque / Integridade |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| Baseline V1 | Smoke (`3 VUs`, `45s`) | `4,34 /s` | `108 ms` | `1,99 s` | `4,08 s` | `2.210` | `66.010` N+1 em `vehicle_images` |
| Baseline V1 | Votos (`50 × 1`) | `21,4 /s` | `1,16 s` | `1,28 s` | `1,28 s` | — | **46/50 lost updates (92%)**: `334` vs. `380` |
| Baseline V1 | Realista (`2 → 12`) | `6,42 /s` | `55,1 ms` | `1,47 s` | `1,79 s` | `7.440` | ~370k queries, Feed `1,76 s`, `226 MB`, Hikari `8/10` |
| Opt. #01 | Votos (`50 × 1`) | `20,2 /s` | `1,12 s` | `1,33 s` | `1,34 s` | — | **0 lost updates (`380/380`)**; bug cold-start `jjwt`* |
| Opt. #01 | Realista (`2 → 12`) | `6,55 /s` | `39,1 ms` | `431 ms` | `698 ms` | `743` | DB `vehicle_images` `−96,7%`, Feed `564 ms` |
| Opt. #02 | Votos a frio (`50`) | `16,8 /s` | `1,25 s` | `1,56 s` | `1,56 s` | — | **0 lost updates + 0 erros a frio** |
| Opt. #02 | Realista (`2 → 12`) | `6,61 /s` | **12,0 ms** | **26,0 ms** | **78,2 ms** | **32,4** | **3.142 queries (`−99,2%`), 16 MB, Hikari 1/10** |
| Opt. #02 | Stress (`20 → 250`) | **271 /s** | **7,7 ms** | **24,8 ms** | **74,3 ms** | `643` | **0 erros 5xx, 0 dropped, CPU 80,9%** |
| Opt. #02 | Ruptura (`250 → 550`) | `125–184` | `1,41 s` | `3,38 s` | `4,48 s` | `275` | **Breakpoint >270 req/s**: CPU `100%`, `26,8k` dropped |

> **Legenda de erros HTTP (`5xx`):** registraram-se **0% de erros HTTP `5xx`** em todas as rodadas estabilizadas até o teto de **271 req/s**. *\*Na Opt. #01, uma execução inicial a frio expôs `1/50` exceções de `ServiceLoader` no `jjwt`, corrigida na Opt. #02; a sonda de ruptura acima de `270 req/s` teve `26.853` `dropped_iterations`.*

---

## 4. Detalhamento Técnico por Etapa

### 4.1 Baseline V1 — Diagnóstico Inicial (`b5b49b2`)

1. **Corrupção silenciosa sob concorrência (`perf/k6/vote-concurrency.js`):** 50 usuários distintos enviaram `POST /chronic-issues/11/vote` simultaneamente (estado inicial: `330` votos). Todas as 50 requisições devolveram **`HTTP 200 OK`** e gravaram `+50` linhas em `issue_votes` (`380`), mas o contador `chronic_issues.useful_votes` subiu apenas `+4` (`334`) — **46 votos perdidos (92%)** devido ao padrão *read-modify-write* em memória sem controle de concorrência.
2. **Tempestade N+1 e payload sem paginação (`perf/k6/realistic-load.js`):** sob carga mista em modelo aberto (`2 → 6 → 12` iters/s, 2 min), a vazão aplicada de **6,42 req/s** já levou o sistema próximo ao limite (`p95 = 1,47 s`, HikariCP em `8/10`, Tomcat em `10` threads, GC max `127 ms`). O Feed devolvia todos os `1.610` veículos sem paginação (~1 MB/req, `226 MB` em 2 min) e disparou **349.370 consultas N+1** em `vehicle_images` sem índice, consumindo **124,65 s** (~94% do tempo de DB) e varrendo **1,48 bilhão** de tuplas em `Seq Scan` (pico de `7.440 /s`). Em `/comments`, o efeito Zipf apareceu nitidamente: `p50` de `34,1 ms` contra **`p99 = 1,66 s`**.

### 4.2 Otimização #01 — Persistência e Concorrência Atômica (`1329a03`)

Isolando exclusivamente banco de dados e concorrência (mantendo N+1 e paginação intactos):

- **Intervenções:** migration `V4__add_fk_indexes.sql` criando **15 índices B-Tree** em chaves estrangeiras (sem duplicar constraints `UNIQUE`) e substituição do *read-modify-write* em `IssueVoteService` por `@Modifying` com incremento atômico direto no PostgreSQL, tratando `DataIntegrityViolationException`.
- **Impacto:** *lost updates* caíram de **46 para 0** (`380/380` íntegro); `p95` global caiu **`−70,7%`** (`1,47 s → 431 ms`), `Seq Scans/s` caíram **`−90%`** (`7.440 → 743 /s`), o tempo de DB em `vehicle_images` caiu **`−96,7%`** (`124,6 s → 4,1 s`, média `0,01 ms/query`) e o uso de HikariCP (`8 → 4`) e Tomcat (`10 → 5`) caiu pela metade.
- **Achado residual e bug de cold-start:** mesmo com o banco em `0,01 ms/query`, o Feed ainda levava **564 ms** pelos `1.610` round-trips JDBC e `1 MB` de JSON. Adicionalmente, o primeiro disparo a frio revelou `NoSuchElementException` (`1/50` threads) no `ServiceLoader` não thread-safe do `jjwt 0.12.3` ao reconstruir `JwtParser` por requisição.

### 4.3 Otimização #02 — Fim dos N+1, Paginação em 2 Passos e Fix JWT (`fc675dc`)

- **Intervenções:** paginação SQL no Feed (`size=20`, `ORDER BY id DESC`) em **2 passos** (`Page<UserVehicle>` via `EXISTS` seguida de 1 busca em lote `WHERE user_vehicle_id IN (:ids)`, evitando paginação em memória `HHH90003004`), atualização do frontend React, remoção dos N+1 em Comentários (`JOIN FETCH` + checagem de dono em lote) e Modelos Crônicos (1 query única) e cache do `JwtParser` como campo `final` thread-safe.
- **Impacto:** **0 lost updates + 0 erros em cold-start**; `p95` global caiu para **26,04 ms** (`56×` sobre o Baseline), Feed para **23 ms** (`76×`), Comentários `p99` para **50,3 ms**, queries totais para **3.142** (`−99,2%`), tempo total de DB para **1,02 s** (`128×` menos carga), rede para **16 MB** (`−92,9%`), HikariCP em **1/10** e Tomcat em **2** threads.

---

## 5. CI/CD com Performance Gate no Jenkins (`33c9a5a`)

Para travar regressões automaticamente, estruturou-se um Jenkins local via Docker + JCasC (`ci/jenkins/`, `docker-compose.jenkins.yml` e `Jenkinsfile`) com Maven, Node 20 e k6 embutidos, executando 6 estágios: Checkout, Backend Tests (`131` testes JUnit), Frontend Build (`npm ci`, `npx tsc -b --noEmit`, `npm run build`), Preflight de Observabilidade, **k6 Smoke Gate** (falha se `p95 >= 200 ms` ou qualquer erro) e **Post-Check no Prometheus** (falha se `hikaricp_connections_pending > 0`), arquivando `jenkins-smoke-summary.json` e `jenkins-prometheus-snapshot.json`.

### 5.1 Prova Real do Performance Gate (Injeção de Regressão)

Para comprovar o funcionamento da trava, uma regressão real foi injetada temporariamente no `car-service` (desativando a paginação padrão `size=20 → 2000` e reintroduzindo o N+1 `lazy` de imagens, preservando `100%` do contrato JSON e dos testes unitários) e em seguida revertida. O limite de **200 ms** fica entre o comportamento normal (~75 ms) e o regredido (`457 ms`), com margem contra ruído de execução sem perder sensibilidade para regressões reais.

| Build | Status | Duração | JUnit / Front | k6 Gate | Snapshot Prometheus | Resultado Observado |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| `#1` (Inicial) | **SUCCESS** | `218,8 s` | PASS / PASS | PASS (`75,1 ms`) | PASS (`0` pend.) | 1ª execução fria (cache Maven/npm) |
| `#2` (N+1) | **FAILURE** | `123,8 s` | **PASS / PASS** | **FAIL (`exit 99`)** | **SKIPPED (pulado após falha do k6, `exit 99`)*** | **`p95 = 457,35 ms`**, `p99 = 1,30 s`, `91 MB` |
| `#3` (Revert.) | **SUCCESS** | `121,5 s` | PASS / PASS | PASS (`73,8 ms`) | PASS (`0` pend.) | `p99 = 100,23 ms`, `12 MB`, Feed `37 ms` |

> **Validação real do Performance Gate no Jenkins:** no Build `#2`, `100%` dos testes unitários (`131/131`) e o build do frontend passaram, mas o k6 barrou o pipeline (`exit 99`). *\*O estágio **Snapshot Prometheus (Post-Check)** foi **pulado (`SKIPPED`)** pelo Jenkins (`Stage "Snapshot Prometheus (Post-Check)" skipped due to earlier failure(s)`), e não falhou por `hikaricp_connections_pending > 0`; no Stage View do Jenkins, o estágio pulado aparece pintado de vermelho (`158 ms`) em cascata após a falha do estágio anterior.*

---

## 6. Stress Test, Breakpoint e Capacity Planning

O script `perf/k6/stress.js` (`ramping-arrival-rate`, `20 → 250` iters/s em 3 min, mix `90%` leitura / `10%` escrita orgânica) e a sonda de ruptura (`250 → 550` iters/s) foram executados sobre a versão otimizada para identificar o teto e o primeiro recurso a saturar. *Nota: o stress test não foi executado sobre o Baseline V1; do Baseline conhece-se apenas a carga aplicada de `6,42 req/s` (`p95 = 1,47 s`), não seu ponto de ruptura exato.*

| Degrau (alvo) | Janela | req/s | p50 | p95 | p99 | CPU | Hikari | Tomcat | GC (ms/s) | Seq / Idx |
| :--- | :---: | ---: | ---: | ---: | ---: | ---: | :---: | :---: | ---: | ---: |
| 1. `20 iters/s` | `0–30s` | `23,2` | `11,2 ms` | `20,2 ms`* | `48,5 ms` | `22,0%` | `0 / 0` | `1` | `0,7` | `50 / 1.352` |
| 2. `50 iters/s` | `30–60s` | `47,4` | `9,1 ms` | `15,1 ms` | `25,9 ms` | `35,6%` | `1 / 0` | `1` | `2,0` | `124 / 6.177` |
| 3. `100 iters/s` | `60–90s` | `99,8` | `7,1 ms` | `11,4 ms` | `28,0 ms` | `34–50%` | `1 / 0` | `2` | `1,6` | `244 / 11.841` |
| 4. `150 iters/s` | `90–120s` | `157,6` | `6,6 ms` | `13,1 ms` | `41,5 ms` | `52–57%` | `1 / 0` | `3` | `2,9` | `380 / 18.676` |
| **5. `200 iters/s`** | **`120–150s`** | **`213,3`** | **`6,6 ms`** | **`12,5 ms`** | **`32,5 ms`** | **`62–69%`** | **`3 / 0`** | **`5`** | **`4,5`** | **`530 / 27.001`** |
| 6. `250 iters/s` | `150–180s` | `271,2` | `6,8 ms` | `14,7–25,6 ms` | `32,3–77,2 ms` | `77–80,9%` | `4 / 0` | `5` | `4,9–5,5` | `643 / 31.093` |
| Sonda Ruptura | `250 → 550` | `125–184` | `1,1–1,5 s` | **`2,7–3,6 s`** | `3,6–5,0 s` | **`100,0%`** | **`10 / 189`** | **`200`** | `19–36` | `275 / 14k` |

> *Curva de saturação no Prometheus (`step=15s`). \*Em `t=15s` ocorreu pico transitório de aquecimento JIT/C2 de `309,7 ms`, estabilizando em `20,2 ms` em `t=30s`.*

- **Breakpoint e efeito dominó (*thrashing*):** acima de ~270–290 req/s, a **CPU da JVM (2 vCPU) atingiu 100% primeiro** (enquanto o PostgreSQL manteve *cache hit* `>99,9%`), sufocada pela serialização de listas não paginadas (`/comments` retornou `1,13M` de linhas e `/chronic-issues/models` `873k` linhas em 3 min). O colapso foi abrupto: Tomcat lotou (`200/200`), HikariCP enfileirou (`10/10` + `189` pending), `p95` saltou para `3,38 s` (`26.853` `dropped_iterations`) e a vazão recuou para `125–184 req/s`.
- **Margem operacional conservadora:** devido ao colapso abrupto logo acima de `271 req/s` (CPU ~81%), adotou-se como referência segura o **Degrau 5 (~200–210 req/s, `p95 = 12,5 ms`)**, que opera **22–26% abaixo do teto medido de 271 req/s** e preserva **31–38% de folga de CPU** (uso entre `62–69%`) para absorver rajadas e pausas de GC.

| Perfil de Uso | `think_time` | Margem Segura (`200–210 req/s`) | Teto Medido (`271 req/s`) |
| :--- | :---: | :---: | :---: |
| **Navegação intensa** (rolagem rápida / múltiplos cliques) | `5 s / req` | ~1.000–1.050 usuários | ~1.355 usuários |
| **Navegação normal** (uso típico SaaS) | `10 s / req` | **~2.000–2.100 usuários** | ~2.710 usuários |
| **Leitura calma** (leitura de crônicos e comentários) | `15 s / req` | ~3.000–3.150 usuários | ~4.065 usuários |

> *Estimativa de capacidade (pós-otimização) para 1 réplica de `2 vCPU / 1 GB RAM` (`Usuários ≈ req/s × think_time`).*

---

## 7. Trade-offs Medidos

Otimizações de performance sempre envolvem compensações práticas. Dois pontos concretos foram observados e medidos:

1. **Integridade vs. Latência em escrita altamente concorrente:** na comparação direta a quente (Baseline vs. Otimização #01), o `p95` dos 50 votos simultâneos no mesmo registro foi de **`1,28 s` (Baseline) para `1,33 s` (Opt. #01)** — ou seja, **não melhorou nem piorou de forma relevante**. O ganho nessa correção foi estritamente de **integridade** (`92% → 0%` de perda), não de velocidade. *(O valor de `1,56 s` da Otimização #02 foi medido a frio e não entra na comparação direta.)*
2. **Custo de espaço e *write amplification* dos 15 índices (`V4__add_fk_indexes.sql`):** auditando `pg_table_size`, `pg_indexes_size` e `pg_stat_user_indexes` após `pg_stat_reset()` + 1× `realistic-load.js` + 1× `vote-concurrency.js`:
   - **Espaço em disco:** as 14 tabelas de domínio ocupam **7.736 kB**, todos os índices somam **3.848 kB** (`49,7%` das tabelas) e os 15 índices da `V4` correspondem a **952 kB** (`12,3%` das tabelas; total geral ~11 MB).
   - **Índices ativos vs. ociosos:** **7 de 15 índices** (`552 kB`, `58%` da V4) foram efetivamente acionados (liderados por `idx_user_vehicles_model_id` com `921` scans e `idx_vehicle_images_user_vehicle_id` com `650` scans), enquanto **8 de 15** (`400 kB`, `42%`) ficaram com **`idx_scan = 0`**.
   - **Destaque crítico (`idx_issue_votes_user_id`):** maior índice individual da V4 (**224 kB**), registrou `idx_scan = 0` — gerando custo extra em todo `INSERT` de voto sem leitura associada no workload atual (a unicidade já usa `uk_issue_vote_user`, com `50` scans). É candidato direto à remoção caso não haja consulta futura de histórico de votos por usuário. Os outros 7 ociosos são preventivos para fluxos não cobertos pelo k6 (setups, ocorrências e badges).

---

## 8. Validação no Navegador e Limitações do Experimento

### 8.1 Validação Real no Frontend (DevTools)

Navegando manualmente no Feed conectado à base populada (`2.000` veículos), o Chrome DevTools registrou **LCP = 0,39 s** (`< 2,5 s`), **CLS = 0**, **INP = 24 ms** (`< 200 ms`) e `GET /user-vehicles/feed?page=0&size=20` com *TTFB* de **49,87 ms** (total **72,43 ms**, payload de **~12,9 kB**). Foram observados três pontos de atenção para iteração futura: ausência de compressão HTTP (`server.compression.enabled=true` desligado por padrão), disparo duplo do Feed em modo dev (`<StrictMode>`, a confirmar em build de produção) e erros `404` no console oriundos de URLs sintéticas de imagens do seed.

### 8.2 Limitações Metodológicas

Para interpretar os resultados com rigor, devem ser consideradas quatro limitações explícitas deste laboratório:

- **Ambiente compartilhado e banco sem cota:** o gerador de carga (`k6`), o `car-service` e o `postgres-perf` rodaram no mesmo host Docker, e apenas o `car-service` teve limite explícito de CPU/RAM (o PostgreSQL não recebeu teto rígido de recursos).
- **Dataset integralmente em RAM:** com ~11 MB totais, o banco inteiro cabe no *shared_buffers*/cache do sistema operacional. O *Cache Hit Ratio* de `>99,9%` só se sustenta nesse volume; em bases de dezenas de GB (excedendo a RAM), I/O de disco e o `COUNT(*)` da paginação passarão a dominar antes da CPU.
- **Execuções pontuais por cenário:** cada bateria comparativa corresponde a 1 execução controlada sobre `t=0` restaurado (com validação adicional em builds do Jenkins e na auditoria de índices), e não à média estatística de múltiplas repetições com intervalo de confiança.
- **Aproximação de *think_time*:** a fórmula `req/s × think_time` assume 1 requisição por interação. Como uma tela real pode disparar múltiplas APIs simultâneas (além de ativos estáticos), o número efetivo de usuários simultâneos cai proporcionalmente à quantidade de chamadas por tela.

---

## 9. Decisão Arquitetural e Próximos Passos

Apesar de o Stress Test apontar exatamente quais otimizações serão necessárias caso a demanda ultrapasse ~200–210 req/s por réplica (paginação em `/comments`, cache curto em `/chronic-issues/models`, migração de `Page/COUNT(*)` para `Slice`/cursor em bases maiores ou remoção de `idx_issue_votes_user_id`), decidiu-se **não introduzir Redis nem complexidade operacional adicional neste estágio**. Conhecer o teto real e o recurso limitante evita otimização prematura e direciona os próximos passos para itens de maior risco imediato em produção: blindagem de chamadas externas à FIPE (**H3**), higiene de chamadas/compressão no frontend (**H4**) e testes futuros com massa de dados acima da RAM disponível.
