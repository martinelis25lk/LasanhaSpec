-- =========================================================
-- LasanhaSpec - reset.sql
-- Limpa apenas as tabelas semeadas no banco lasanhaspec_perf
-- =========================================================
DO $$
BEGIN
    IF current_database() <> 'lasanhaspec_perf' THEN
        RAISE EXCEPTION 'Seed so roda no banco lasanhaspec_perf (atual: %)', current_database();
    END IF;
END $$;

TRUNCATE TABLE
    comments,
    issue_votes,
    issue_occurrences,
    chronic_issues_symptoms,
    chronic_issue_preventive_maintenance,
    chronic_issues,
    vehicle_images,
    user_vehicles,
    vehicle_models,
    users
RESTART IDENTITY CASCADE;