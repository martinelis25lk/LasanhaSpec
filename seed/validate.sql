-- =========================================================================================
-- LasanhaSpec - validate.sql
-- 1) Checagens de consistência (cada query DEVE retornar ZERO linhas)
-- 2) Relatório de contagens, share Zipf (item #1 e top 20%), cobertura de modelos e feed
-- =========================================================================================

\pset pager off

-- Define defaults do perfil pequeno caso as variáveis de sessão não estejam definidas na conexão atual
DO $$
BEGIN
    IF current_setting('seed.n_users', true) IS NULL THEN
        PERFORM set_config('seed.n_users', '500', false);
        PERFORM set_config('seed.n_models', '100', false);
        PERFORM set_config('seed.n_issues_approved', '300', false);
        PERFORM set_config('seed.n_issues_other', '40', false);
        PERFORM set_config('seed.n_vehicles', '2000', false);
        PERFORM set_config('seed.n_comments', '20000', false);
        PERFORM set_config('seed.n_votes', '30000', false);
        PERFORM set_config('seed.n_occurrences', '4000', false);
    END IF;
END $$;

\echo '======================================================================'
\echo '1. CHECAGENS DE CONSISTENCIA (CADA QUERY DEVE RETORNAR 0 LINHAS)'
\echo '======================================================================'

\echo '--- [1.0] Contagem exata de cada tabela != parametro esperado ---'
WITH expected_counts AS (
    SELECT 'users' AS tabela,                (SELECT COUNT(*) FROM users) AS real_cnt,                                    (current_setting('seed.n_users')::bigint + 1) AS exp_cnt
    UNION ALL
    SELECT 'vehicle_models',                 (SELECT COUNT(*) FROM vehicle_models),                                       current_setting('seed.n_models')::bigint
    UNION ALL
    SELECT 'user_vehicles',                  (SELECT COUNT(*) FROM user_vehicles),                                        current_setting('seed.n_vehicles')::bigint
    UNION ALL
    SELECT 'chronic_issues (APPROVED)',      (SELECT COUNT(*) FROM chronic_issues WHERE status = 'APPROVED'),             current_setting('seed.n_issues_approved')::bigint
    UNION ALL
    SELECT 'chronic_issues (OTHER)',         (SELECT COUNT(*) FROM chronic_issues WHERE status <> 'APPROVED'),            current_setting('seed.n_issues_other')::bigint
    UNION ALL
    SELECT 'issue_votes',                    (SELECT COUNT(*) FROM issue_votes),                                          current_setting('seed.n_votes')::bigint
    UNION ALL
    SELECT 'issue_occurrences',              (SELECT COUNT(*) FROM issue_occurrences),                                    current_setting('seed.n_occurrences')::bigint
    UNION ALL
    SELECT 'comments',                       (SELECT COUNT(*) FROM comments),                                             current_setting('seed.n_comments')::bigint
)
SELECT tabela, real_cnt, exp_cnt
FROM expected_counts
WHERE real_cnt <> exp_cnt;

\echo '--- [1.1] Contadores desnormalizados != contagem real ---'
SELECT
    ci.id AS issue_id,
    ci.useful_votes,
    COALESCE(v.u_cnt, 0) AS real_useful_votes,
    ci.not_useful_votes,
    COALESCE(v.nu_cnt, 0) AS real_not_useful_votes,
    ci.occurrences,
    COALESCE(o.occ_cnt, 0) AS real_occurrences
FROM chronic_issues ci
LEFT JOIN (
    SELECT
        issue_id,
        COUNT(*) FILTER (WHERE vote_type = 'USEFUL') AS u_cnt,
        COUNT(*) FILTER (WHERE vote_type = 'NOT_USEFUL') AS nu_cnt
    FROM issue_votes
    GROUP BY issue_id
) v ON v.issue_id = ci.id
LEFT JOIN (
    SELECT issue_id, COUNT(*) AS occ_cnt
    FROM issue_occurrences
    GROUP BY issue_id
) o ON o.issue_id = ci.id
WHERE ci.useful_votes <> COALESCE(v.u_cnt, 0)
   OR ci.not_useful_votes <> COALESCE(v.nu_cnt, 0)
   OR ci.occurrences <> COALESCE(o.occ_cnt, 0);

\echo '--- [1.2] Voto / comentario / ocorrencia em issue NAO APPROVED ---'
SELECT 'VOTE_ON_NON_APPROVED' AS check_type, iv.id AS record_id, ci.id AS issue_id, ci.status
FROM issue_votes iv
JOIN chronic_issues ci ON ci.id = iv.issue_id
WHERE ci.status <> 'APPROVED'
UNION ALL
SELECT 'COMMENT_ON_NON_APPROVED', c.id, ci.id, ci.status
FROM comments c
JOIN chronic_issues ci ON ci.id = c.issue_id
WHERE ci.status <> 'APPROVED'
UNION ALL
SELECT 'OCCURRENCE_ON_NON_APPROVED', io.id, ci.id, ci.status
FROM issue_occurrences io
JOIN chronic_issues ci ON ci.id = io.issue_id
WHERE ci.status <> 'APPROVED';

\echo '--- [1.3] Ocorrencia cujo veiculo e de modelo diferente do issue ---'
SELECT
    io.id AS occurrence_id,
    io.issue_id,
    ci.vehicle_catalog_model_id AS issue_model_id,
    io.user_vehicle_id,
    uv.vehicle_catalog_model_id AS vehicle_model_id
FROM issue_occurrences io
JOIN chronic_issues ci ON ci.id = io.issue_id
JOIN user_vehicles uv ON uv.id = io.user_vehicle_id
WHERE ci.vehicle_catalog_model_id <> uv.vehicle_catalog_model_id;

\echo '--- [1.4] Usuario com mais de 5 veiculos ---'
SELECT user_id, COUNT(*) AS vehicle_count
FROM user_vehicles
GROUP BY user_id
HAVING COUNT(*) > 5;

\echo '--- [1.5] Veiculo com imagem e sem exatamente 1 primary_image = true (ou > 5 imagens) ---'
SELECT
    user_vehicle_id,
    COUNT(*) AS total_images,
    COUNT(*) FILTER (WHERE primary_image = true) AS primary_count
FROM vehicle_images
GROUP BY user_vehicle_id
HAVING COUNT(*) FILTER (WHERE primary_image = true) <> 1
    OR COUNT(*) > 5;

\echo '--- [1.6] Reply cujo parent_comment e de outro issue ---'
SELECT
    child.id AS reply_id,
    child.issue_id AS reply_issue_id,
    parent.id AS parent_id,
    parent.issue_id AS parent_issue_id
FROM comments child
JOIN comments parent ON parent.id = child.parent_comment_id
WHERE child.issue_id <> parent.issue_id;

\echo '--- [1.7] Comentario anterior ao created_at do issue (ou reply anterior ao parent) ---'
SELECT
    'COMMENT_BEFORE_ISSUE' AS check_type,
    c.id AS comment_id,
    c.created_at AS comment_created_at,
    ci.created_at AS ref_created_at
FROM comments c
JOIN chronic_issues ci ON ci.id = c.issue_id
WHERE c.created_at <= ci.created_at
UNION ALL
SELECT
    'REPLY_BEFORE_PARENT',
    child.id,
    child.created_at,
    parent.created_at
FROM comments child
JOIN comments parent ON parent.id = child.parent_comment_id
WHERE child.created_at <= parent.created_at;

\echo '--- [1.8] cost_min > cost_max ou millage_min > millage_max ---'
SELECT id, cost_min, cost_max, millage_min, millage_max
FROM chronic_issues
WHERE cost_min > cost_max
   OR millage_min > millage_max;

\echo '--- [1.9] Sequences atras do MAX(id) de alguma tabela ---'
WITH seq_checks AS (
    SELECT 'users' AS tbl,             (SELECT COALESCE(MAX(id), 0) FROM users) AS max_id,             (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('users', 'id'), '.', 2)) AS seq_val
    UNION ALL
    SELECT 'vehicle_models',           (SELECT COALESCE(MAX(id), 0) FROM vehicle_models),              (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('vehicle_models', 'id'), '.', 2))
    UNION ALL
    SELECT 'user_vehicles',            (SELECT COALESCE(MAX(id), 0) FROM user_vehicles),               (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('user_vehicles', 'id'), '.', 2))
    UNION ALL
    SELECT 'vehicle_images',           (SELECT COALESCE(MAX(id), 0) FROM vehicle_images),              (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('vehicle_images', 'id'), '.', 2))
    UNION ALL
    SELECT 'chronic_issues',           (SELECT COALESCE(MAX(id), 0) FROM chronic_issues),              (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('chronic_issues', 'id'), '.', 2))
    UNION ALL
    SELECT 'comments',                 (SELECT COALESCE(MAX(id), 0) FROM comments),                    (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('comments', 'id'), '.', 2))
    UNION ALL
    SELECT 'issue_occurrences',        (SELECT COALESCE(MAX(id), 0) FROM issue_occurrences),           (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('issue_occurrences', 'id'), '.', 2))
    UNION ALL
    SELECT 'issue_votes',              (SELECT COALESCE(MAX(id), 0) FROM issue_votes),                 (SELECT last_value FROM pg_sequences WHERE sequencename = split_part(pg_get_serial_sequence('issue_votes', 'id'), '.', 2))
)
SELECT tbl, max_id, seq_val
FROM seq_checks
WHERE seq_val < max_id;

\echo '======================================================================'
\echo '2. RELATORIO DE CONTAGENS E DISTRIBUICAO'
\echo '======================================================================'

\echo '--- [2.1] Contagem por tabela (Real vs Esperado) ---'
SELECT 'users' AS tabela, COUNT(*) AS real_total, (current_setting('seed.n_users')::bigint + 1)::text AS esperado FROM users
UNION ALL SELECT 'vehicle_models', COUNT(*), current_setting('seed.n_models') FROM vehicle_models
UNION ALL SELECT 'user_vehicles', COUNT(*), current_setting('seed.n_vehicles') FROM user_vehicles
UNION ALL SELECT 'vehicle_images', COUNT(*), '~85% veiculos x 1..4 imgs' FROM vehicle_images
UNION ALL SELECT 'chronic_issues', COUNT(*), (current_setting('seed.n_issues_approved')::bigint + current_setting('seed.n_issues_other')::bigint)::text FROM chronic_issues
UNION ALL SELECT 'chronic_issues_symptoms', COUNT(*), '1..4 por issue' FROM chronic_issues_symptoms
UNION ALL SELECT 'chronic_issue_preventive_maintenance', COUNT(*), '0..3 por issue' FROM chronic_issue_preventive_maintenance
UNION ALL SELECT 'issue_votes', COUNT(*), current_setting('seed.n_votes') FROM issue_votes
UNION ALL SELECT 'issue_occurrences', COUNT(*), current_setting('seed.n_occurrences') FROM issue_occurrences
UNION ALL SELECT 'comments', COUNT(*), current_setting('seed.n_comments') FROM comments
UNION ALL SELECT 'setups', COUNT(*), '0' FROM setups
UNION ALL SELECT 'current_setups', COUNT(*), '0' FROM current_setups
UNION ALL SELECT 'badges', COUNT(*), '0' FROM badges
UNION ALL SELECT 'user_badges', COUNT(*), '0' FROM user_badges;

\echo '--- [2.2] Top 10 modelos por numero de issues ---'
SELECT
    vm.id AS model_id,
    vm.brand,
    vm.model,
    vm.year,
    COUNT(ci.id) AS total_issues,
    COUNT(ci.id) FILTER (WHERE ci.status = 'APPROVED') AS approved_issues
FROM vehicle_models vm
LEFT JOIN chronic_issues ci ON ci.vehicle_catalog_model_id = vm.id
GROUP BY vm.id, vm.brand, vm.model, vm.year
ORDER BY total_issues DESC, vm.id ASC
LIMIT 10;

\echo '--- [2.3] Distribuicao Zipf: Share do Item #1 (meta <= 20%) e Top 20% (meta 75% a 85%) ---'
WITH veh_by_model AS (
    SELECT
        vm.id,
        COUNT(uv.id) AS cnt,
        ROW_NUMBER() OVER (ORDER BY COUNT(uv.id) DESC, vm.id ASC) AS rn,
        NTILE(5) OVER (ORDER BY COUNT(uv.id) DESC, vm.id ASC) AS quintil
    FROM vehicle_models vm
    LEFT JOIN user_vehicles uv ON uv.vehicle_catalog_model_id = vm.id
    GROUP BY vm.id
),
iss_by_model AS (
    -- Medido sobre o pool de modelos elegiveis para issues APPROVED (75% de n_models) e sobre todos os modelos
    SELECT
        vm.id,
        COUNT(ci.id) AS cnt,
        ROW_NUMBER() OVER (ORDER BY COUNT(ci.id) DESC, vm.id ASC) AS rn,
        NTILE(5) OVER (ORDER BY COUNT(ci.id) DESC, vm.id ASC) AS quintil
    FROM vehicle_models vm
    LEFT JOIN chronic_issues ci ON ci.vehicle_catalog_model_id = vm.id
    GROUP BY vm.id
),
com_by_issue AS (
    SELECT
        ci.id,
        COUNT(c.id) AS cnt,
        ROW_NUMBER() OVER (ORDER BY COUNT(c.id) DESC, ci.id ASC) AS rn,
        NTILE(5) OVER (ORDER BY COUNT(c.id) DESC, ci.id ASC) AS quintil
    FROM chronic_issues ci
    LEFT JOIN comments c ON c.issue_id = ci.id
    WHERE ci.status = 'APPROVED'
    GROUP BY ci.id
),
vot_by_issue AS (
    SELECT
        ci.id,
        COUNT(iv.id) AS cnt,
        ROW_NUMBER() OVER (ORDER BY COUNT(iv.id) DESC, ci.id ASC) AS rn,
        NTILE(5) OVER (ORDER BY COUNT(iv.id) DESC, ci.id ASC) AS quintil
    FROM chronic_issues ci
    LEFT JOIN issue_votes iv ON iv.issue_id = ci.id
    WHERE ci.status = 'APPROVED'
    GROUP BY ci.id
),
occ_by_issue AS (
    SELECT
        ci.id,
        COUNT(io.id) AS cnt,
        ROW_NUMBER() OVER (ORDER BY COUNT(io.id) DESC, ci.id ASC) AS rn,
        NTILE(5) OVER (ORDER BY COUNT(io.id) DESC, ci.id ASC) AS quintil
    FROM chronic_issues ci
    LEFT JOIN issue_occurrences io ON io.issue_id = ci.id
    WHERE ci.status = 'APPROVED'
    GROUP BY ci.id
)
SELECT
    'veiculos_por_modelo' AS metrica,
    ROUND(100.0 * MAX(cnt) FILTER (WHERE rn = 1) / NULLIF(SUM(cnt), 0), 2) AS share_item_1_pct,
    ROUND(100.0 * SUM(cnt) FILTER (WHERE quintil = 1) / NULLIF(SUM(cnt), 0), 2) AS share_top_20_pct
FROM veh_by_model
UNION ALL
SELECT
    'issues_por_modelo',
    ROUND(100.0 * MAX(cnt) FILTER (WHERE rn = 1) / NULLIF(SUM(cnt), 0), 2),
    ROUND(100.0 * SUM(cnt) FILTER (WHERE quintil = 1) / NULLIF(SUM(cnt), 0), 2)
FROM iss_by_model
UNION ALL
SELECT
    'comentarios_por_issue',
    ROUND(100.0 * MAX(cnt) FILTER (WHERE rn = 1) / NULLIF(SUM(cnt), 0), 2),
    ROUND(100.0 * SUM(cnt) FILTER (WHERE quintil = 1) / NULLIF(SUM(cnt), 0), 2)
FROM com_by_issue
UNION ALL
SELECT
    'votos_por_issue',
    ROUND(100.0 * MAX(cnt) FILTER (WHERE rn = 1) / NULLIF(SUM(cnt), 0), 2),
    ROUND(100.0 * SUM(cnt) FILTER (WHERE quintil = 1) / NULLIF(SUM(cnt), 0), 2)
FROM vot_by_issue
UNION ALL
SELECT
    'ocorrencias_por_issue',
    ROUND(100.0 * MAX(cnt) FILTER (WHERE rn = 1) / NULLIF(SUM(cnt), 0), 2),
    ROUND(100.0 * SUM(cnt) FILTER (WHERE quintil = 1) / NULLIF(SUM(cnt), 0), 2)
FROM occ_by_issue;

\echo '--- [2.4] Cobertura de modelos (meta: >= 80% com 1+ veiculo e >= 20% sem issue APPROVED) ---'
WITH model_stats AS (
    SELECT
        vm.id,
        COUNT(DISTINCT uv.id) AS veh_cnt,
        COUNT(DISTINCT ci.id) FILTER (WHERE ci.status = 'APPROVED') AS app_issue_cnt
    FROM vehicle_models vm
    LEFT JOIN user_vehicles uv ON uv.vehicle_catalog_model_id = vm.id
    LEFT JOIN chronic_issues ci ON ci.vehicle_catalog_model_id = vm.id
    GROUP BY vm.id
)
SELECT
    COUNT(*) AS total_models,
    COUNT(*) FILTER (WHERE veh_cnt >= 1) AS models_with_1plus_vehicle,
    ROUND(100.0 * COUNT(*) FILTER (WHERE veh_cnt >= 1) / NULLIF(COUNT(*), 0), 2) AS pct_models_with_1plus_vehicle,
    COUNT(*) FILTER (WHERE app_issue_cnt = 0) AS models_without_approved_issue,
    ROUND(100.0 * COUNT(*) FILTER (WHERE app_issue_cnt = 0) / NULLIF(COUNT(*), 0), 2) AS pct_models_without_approved_issue
FROM model_stats;

\echo '--- [2.5] Distribuicao de severity e status em chronic_issues ---'
SELECT
    'STATUS' AS dimensao,
    status AS valor,
    COUNT(*) AS qtd,
    ROUND(100.0 * COUNT(*) / SUM(COUNT(*)) OVER (), 2) AS percentual
FROM chronic_issues
GROUP BY status
UNION ALL
SELECT
    'SEVERITY' AS dimensao,
    severity AS valor,
    COUNT(*) AS qtd,
    ROUND(100.0 * COUNT(*) / SUM(COUNT(*)) OVER (), 2) AS percentual
FROM chronic_issues
GROUP BY severity
ORDER BY dimensao, valor;

\echo '--- [2.6] Numero de veiculos que aparecem no feed (active = true + com imagem) ---'
SELECT
    COUNT(*) AS total_vehicles,
    COUNT(*) FILTER (WHERE active = true) AS active_vehicles,
    COUNT(*) FILTER (WHERE active = true AND EXISTS (
        SELECT 1 FROM vehicle_images vi WHERE vi.user_vehicle_id = uv.id
    )) AS feed_eligible_vehicles,
    ROUND(100.0 * COUNT(*) FILTER (WHERE active = true AND EXISTS (
        SELECT 1 FROM vehicle_images vi WHERE vi.user_vehicle_id = uv.id
    )) / NULLIF(COUNT(*), 0), 2) AS pct_feed_eligible
FROM user_vehicles uv;