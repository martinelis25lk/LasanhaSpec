# LasanhaSpec

Plataforma para entusiastas de carros modificados, com foco no mercado brasileiro: garagem digital, catálogo técnico e uma base colaborativa de problemas crônicos por modelo.

**Por que "LasanhaSpec"?** Na cultura gearhead, carros que são modificados são carinhosamente chamados de "lasanhas" , porque, como toda boa lasanha, tem várias camadas (peças) empilhadas, e quem monta se diverte no processo e o  nome pegou.

---

## Engenharia de Performance & Observabilidade

O `car-service` passou por um ciclo completo de benchmark controlado (`2 vCPU / 1 GB RAM / Heap 512 MB`, PostgreSQL 15 com `pg_stat_statements`, k6, Prometheus, Grafana e Performance Gate no Jenkins):

- **Latência `p95` (Carga Realista):** caiu de **`1,47 s` → `26,04 ms`** (`−98,2%` / `56×` mais rápido; Feed paginado caiu de `1,76 s` → `23 ms`).
- **Consultas no PostgreSQL (2 min):** caíram de **`~370.000` → `3.142`** (`−99,2%`), com tráfego de rede reduzido de `226 MB` → `16 MB` (`−92,9%`).
- **Votos perdidos sob concorrência:** *lost updates* caíram de **`92%` (`46/50`) → `0%` (`380/380`)** via `UPDATE` atômico em SQL.
- **Capacidade estimada (pós-otimização):** teto medido de **`271 req/s`** (`p95 = 24,79 ms`, `0%` erros `5xx`, CPU ~81%); adotando margem operacional de **`200–210 req/s`** (`22–26%` abaixo do teto, preservando `31–38%` de folga de CPU), **estima-se** suporte a **`~2.000–2.100` usuários simultâneos** (`think_time = 10 s/req`). *(Trata-se de uma estimativa pós-otimização em laboratório — detalhes e limitações no relatório.)*
- **Performance Gate em CI (Jenkins + k6):** validado barrando automaticamente regressão de N+1 (**Build #2 `FAILURE`** com `131/131` JUnit passando mas `p95 = 457,35 ms > 200 ms`, seguido de **Build #3 `SUCCESS`** em `73,8 ms`).

📄 **[Relatório Completo de Métricas, Trade-offs e Limitações](perf/RELATORIO_METRICAS.md)** · ([versão LaTeX](perf/RELATORIO_METRICAS.tex))

---

## O problema

O Brasil tem uma frota de veículos cada vez mais envelhecida, puxada pelo custo alto de carro novo desde a pandemia. Isso significa mais gente dependendo de carro usado, com manutenção mais cara e falhas recorrentes que raramente estão documentadas em algum lugar confiável — o conhecimento fica espalhado em fórum, grupo de WhatsApp e vídeo do YouTube, sem estrutura.

O LasanhaSpec tenta centralizar isso: dado técnico real, histórico de problema por modelo, e uma garagem digital pra acompanhar o que muda no seu carro ao longo do tempo.

## Funcionalidades

**Garagem do usuário** — cadastro de veículos com ficha completa (fábrica vs. atual: potência, torque, peso), múltiplas fotos por carro, upload direto pra S3.

**Catálogo técnico** — base de modelos de fábrica, navegável por marca, com ficha de especificação completa.

**Problemas crônicos por modelo** — base colaborativa de falhas conhecidas: sintoma, severidade, custo estimado, manutenção preventiva, com sistema de votos da comunidade. É o diferencial real do projeto.. não existe em nenhum catálogo técnico genérico, só existe porque é feito por quem realmente lida com esses carros.

**Autenticação e controle de acesso** — JWT + Spring Security, com validação de ownership (um usuário só edita/remove o que é dele).

## Arquitetura

O projeto começou como monolito e está migrando pra microsserviços conforme a necessidade "real" aparece. Sem separar cedo demais só porque "é o que se faz"  .

- `car-service` — domínio principal: veículos, garagem, catálogo, crônicos
- `market-service` — dados externos (preço FIPE)

```mermaid
graph TD
    User((Usuário / Frontend)) -->|HTTP| CarService[car-service]
    CarService -->|REST| MarketService[market-service]
    MarketService -->|HTTP| FIPE[API FIPE externa]
```

> RabbitMQ já está provisionado no `docker-compose.yml` para comunicação assíncrona entre os serviços (ex: evento de veículo criado), mas ainda não está consumido pelo código — está no roadmap, não implementado.

## Stack

**Backend:** Java 17 · Spring Boot 3 · Spring Data JPA / Hibernate · Spring Security (JWT) · PostgreSQL · Flyway · AWS S3

**Frontend:** React · TypeScript · Vite

**Infra:** Docker Compose · GitHub Actions (CI)

## Como subir o ambiente local

1. Copie o arquivo de exemplo e preencha todas as variáveis marcadas com `CHANGE_ME` (senhas do PostgreSQL, RabbitMQ, `JWT_SECRET` em Base64 de 256 bits, `MARKET_SERVICE_PASSWORD`, `GRAFANA_ADMIN_PASSWORD` e `JENKINS_ADMIN_PASSWORD`):

```bash
git clone https://github.com/martinelis25lk/LasanhaSpec.git
cd LasanhaSpec
cp .env.example .env
```

2. Suba os serviços desejados com Docker Compose:

```bash
# Stack principal (PostgreSQL, RabbitMQ, car-service e market-service)
docker compose up -d --build

# Stack isolada de performance e observabilidade (PostgreSQL perf, car-service, Prometheus e Grafana)
docker compose -f docker-compose.perf.yml up -d --build

# Frontend (Vite)
cd frontend && npm ci && npm run dev
```

Frontend em `localhost:5173`, `car-service` em `localhost:8080`, `market-service` em `localhost:8081` (e, na stack de performance, Grafana em `localhost:3000` e Prometheus em `localhost:9090`).

## Status

**Pronto:**
- Autenticação e autorização (JWT + RBAC)
- Garagem do usuário (CRUD completo + galeria de imagens no S3)
- Catálogo de veículos, navegável por marca
- Problemas crônicos com votação
- Suíte de testes (JUnit + Mockito) cobrindo as camadas de serviço e autorização
- Benchmark de performance e observabilidade (k6 + Prometheus + Grafana) — [Relatório de Métricas](perf/RELATORIO_METRICAS.md)

**Em desenvolvimento:**
- Feed social
- Sistema de badges/conquistas
- Importação de gráfico de dinamômetro (CSV)
- Deploy em produção

## Próximos passos

- Microsserviço de consulta de preço de peças (Mercado Livre / eBay / autopeças nacionais), ligando um crônico aprovado a "quais peças isso envolve e quanto custa hoje"
- Ranking de builds verificado por dado real de dyno, não por número autodeclarado

## Autor

Projeto pessoal, desenvolvido como forma de aprendizado prático em arquitetura de microsserviços e full stack Java/React — em desenvolvimento ativo.
