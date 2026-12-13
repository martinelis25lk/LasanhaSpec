-- ============================================================================
-- LasanhaSpec - V4__add_fk_indexes.sql
-- Otimizacao #01: Indices B-Tree nas chaves estrangeiras ainda sem indice
--
-- Nota sobre nao-duplicacao (cobertos por PK / UNIQUE / migrations anteriores):
-- - issue_votes(issue_id)        -> ja coberto por uk_issue_vote_user (issue_id, user_id)
-- - issue_occurrences(issue_id)  -> ja coberto por uk_issue_occurrence_vehicle (issue_id, user_vehicle_id)
-- - user_badges(user_id)         -> ja coberto por uk_user_badges_user_badge (user_id, badge_id)
-- - comments(parent_comment_id)  -> ja coberto por idx_comments_parent_comment_id (V2)
-- ============================================================================

-- 1. Galeria de imagens de veiculos (elimina Seq Scan no N+1 do Feed)
CREATE INDEX idx_vehicle_images_user_vehicle_id
    ON vehicle_images (user_vehicle_id);

-- 2. Comentarios de cronicos (leitura por issue e FK de autor)
CREATE INDEX idx_comments_issue_id
    ON comments (issue_id);

CREATE INDEX idx_comments_user_id
    ON comments (user_id);

-- 3. Problemas cronicos por modelo e status
-- O indice composto (vehicle_catalog_model_id, status) cobre tanto filtros
-- apenas por vehicle_catalog_model_id quanto por (vehicle_catalog_model_id, status).
CREATE INDEX idx_chronic_issues_model_status
    ON chronic_issues (vehicle_catalog_model_id, status);

CREATE INDEX idx_chronic_issues_status
    ON chronic_issues (status);

-- 4. Veiculos de usuarios (garagem por dono, checagem de ownership nos comentarios e FK de modelo)
-- O indice composto (user_id, vehicle_catalog_model_id) cobre tanto filtros
-- apenas por user_id quanto existsByUserIdAndVehicleCatalogModelId.
CREATE INDEX idx_user_vehicles_user_model
    ON user_vehicles (user_id, vehicle_catalog_model_id);

CREATE INDEX idx_user_vehicles_model_id
    ON user_vehicles (vehicle_catalog_model_id);

-- 5. Demais colunas FK nao cobertas pelo prefixo esquerdo de constraints UNIQUE
CREATE INDEX idx_issue_votes_user_id
    ON issue_votes (user_id);

CREATE INDEX idx_issue_occurrences_user_vehicle_id
    ON issue_occurrences (user_vehicle_id);

CREATE INDEX idx_chronic_issues_symptoms_issue_id
    ON chronic_issues_symptoms (chronic_issues_id);

CREATE INDEX idx_chronic_issue_prev_maint_issue_id
    ON chronic_issue_preventive_maintenance (chronic_issues_id);

CREATE INDEX idx_setups_model_id
    ON setups (vehicle_catalog_model_id);

CREATE INDEX idx_current_setups_user_vehicle_id
    ON current_setups (user_vehicle_id);

CREATE INDEX idx_current_setups_based_on_id
    ON current_setups (based_on_id);

CREATE INDEX idx_user_badges_badge_id
    ON user_badges (badge_id);
