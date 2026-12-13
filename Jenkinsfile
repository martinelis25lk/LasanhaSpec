pipeline {
    agent any

    options {
        timestamps()
        timeout(time: 15, unit: 'MINUTES')
        disableConcurrentBuilds()
    }

    environment {
        CAR_SERVICE_URL = "${env.CAR_SERVICE_URL ?: 'http://car-service:8080'}"
        PROMETHEUS_URL  = "${env.PROMETHEUS_URL ?: 'http://prometheus:9090'}"
        LOCAL_REPO_DIR  = '/workspace-repo'
        RESULTS_DIR     = 'perf/results'
    }

    stages {
        stage('Checkout / Workspace Info') {
            steps {
                sh '''#!/usr/bin/env bash
                set -euo pipefail

                if [ -d "${LOCAL_REPO_DIR}" ]; then
                    echo "Sincronizando repositorio local montado (${LOCAL_REPO_DIR}) para o workspace isolado..."
                    rsync -a --delete \
                        --exclude='target/' \
                        --exclude='node_modules/' \
                        --exclude='dist/' \
                        --exclude='seed/dumps/' \
                        --exclude='uploads/' \
                        --exclude='perf/results/' \
                        --exclude='.terraform/' \
                        "${LOCAL_REPO_DIR}/" "${WORKSPACE}/"
                fi

                echo "=== Workspace Info ==="
                echo "Branch : $(git rev-parse --abbrev-ref HEAD)"
                echo "Commit : $(git rev-parse --short HEAD) - $(git log -1 --pretty=%s)"
                echo "Tools  : $(mvn --version | head -n 1) | Node $(node -v) | $(k6 version)"
                '''
            }
        }

        stage('Backend Tests (car-service + market-service)') {
            steps {
                sh '''#!/usr/bin/env bash
                set -euo pipefail

                echo "=== [1/2] car-service: mvn -B test ==="
                (cd car-service && mvn -B test)

                echo "=== [2/2] market-service: mvn -B test ==="
                (cd market-service && mvn -B test)
                '''
            }
            post {
                always {
                    junit allowEmptyResults: false, testResults: 'car-service/target/surefire-reports/*.xml,market-service/target/surefire-reports/*.xml'
                }
            }
        }

        stage('Frontend Build & Typecheck') {
            steps {
                sh '''#!/usr/bin/env bash
                set -euo pipefail
                cd frontend
                npm ci --no-audit --no-fund
                npx tsc -b --noEmit
                npm run build
                '''
            }
        }

        stage('Preflight Observabilidade') {
            steps {
                sh '''#!/usr/bin/env bash
                set -euo pipefail

                echo "Validando car-service em ${CAR_SERVICE_URL}/actuator/health..."
                if ! curl -fsS --max-time 5 "${CAR_SERVICE_URL}/actuator/health" | jq -e '.status == "UP"' >/dev/null; then
                    echo "ERRO: car-service nao esta UP em ${CAR_SERVICE_URL}/actuator/health."
                    echo "Suba a stack de performance primeiro: docker compose -f docker-compose.perf.yml up -d"
                    exit 1
                fi
                echo "OK: car-service UP"

                echo "Validando Prometheus em ${PROMETHEUS_URL}/-/ready..."
                if ! curl -fsS --max-time 5 "${PROMETHEUS_URL}/-/ready" >/dev/null; then
                    echo "ERRO: Prometheus nao esta pronto em ${PROMETHEUS_URL}/-/ready."
                    echo "Suba a stack de performance primeiro: docker compose -f docker-compose.perf.yml up -d"
                    exit 1
                fi
                echo "OK: Prometheus Ready"
                '''
            }
        }

        stage('k6 Smoke Test (Performance Gate)') {
            steps {
                sh '''#!/usr/bin/env bash
                set -euo pipefail
                rm -rf "${RESULTS_DIR}"
                mkdir -p "${RESULTS_DIR}"

                echo "Executando k6 Smoke Test contra ${CAR_SERVICE_URL}..."
                BASE_URL="${CAR_SERVICE_URL}" k6 run \
                    --summary-export="${RESULTS_DIR}/jenkins-smoke-summary.json" \
                    perf/k6/smoke.js
                '''
            }
        }

        stage('Snapshot Prometheus (Post-Check)') {
            steps {
                sh '''#!/usr/bin/env bash
                set -euo pipefail
                mkdir -p "${RESULTS_DIR}"

                # Aguarda um ciclo de scrape (5s) para consolidar metricas do smoke test
                sleep 6

                HIKARI_RAW=$(curl -fsS -G "${PROMETHEUS_URL}/api/v1/query" \
                    --data-urlencode 'query=max_over_time(hikaricp_connections_pending{application="car-service"}[2m])')

                P95_RAW=$(curl -fsS -G "${PROMETHEUS_URL}/api/v1/query" \
                    --data-urlencode 'query=histogram_quantile(0.95, sum by (le, method, uri) (increase(http_server_requests_seconds_bucket{application="car-service", uri!="/actuator/prometheus"}[2m])))')

                jq -n \
                    --arg capturedAt "$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
                    --arg prometheusUrl "${PROMETHEUS_URL}" \
                    --argjson hikari "${HIKARI_RAW}" \
                    --argjson p95 "${P95_RAW}" \
                    '{
                        capturedAt: $capturedAt,
                        prometheusUrl: $prometheusUrl,
                        hikariPendingPeak2m: (
                            if ($hikari.data.result | length) > 0 and ($hikari.data.result[0].value[1] != "NaN")
                            then ($hikari.data.result[0].value[1] | tonumber)
                            else 0
                            end
                        ),
                        p95ByRouteSeconds: (
                            $p95.data.result
                            | map({
                                method: .metric.method,
                                uri: .metric.uri,
                                p95Seconds: (
                                    if .value[1] == "NaN" or .value[1] == "+Inf" or .value[1] == "-Inf"
                                    then null
                                    else ((.value[1] | tonumber) * 1000 | round / 1000)
                                    end
                                )
                            })
                            | sort_by(.p95Seconds // -1)
                            | reverse
                        )
                    }' > "${RESULTS_DIR}/jenkins-prometheus-snapshot.json"

                echo "=== Prometheus Snapshot ==="
                cat "${RESULTS_DIR}/jenkins-prometheus-snapshot.json"

                HIKARI_PENDING=$(jq -r '.hikariPendingPeak2m' "${RESULTS_DIR}/jenkins-prometheus-snapshot.json")
                echo "Pico hikaricp_connections_pending [2m]: ${HIKARI_PENDING}"

                if awk "BEGIN { exit !(${HIKARI_PENDING} > 0) }"; then
                    echo "GATE FAILED: hikaricp_connections_pending (${HIKARI_PENDING}) > 0 indica saturacao do pool!"
                    exit 1
                fi
                echo "GATE PASSED: hikaricp_connections_pending == 0"
                '''
            }
        }
    }

    post {
        always {
            archiveArtifacts artifacts: 'perf/results/*.json', allowEmptyArchive: true, fingerprint: true
        }
    }
}
