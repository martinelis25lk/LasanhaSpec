-- =========================================================
-- LasanhaSpec - seed_large.sql (Perfil Grande - 10x)
-- =========================================================
DO $$
BEGIN
    IF current_database() <> 'lasanhaspec_perf' THEN
        RAISE EXCEPTION 'Seed so roda no banco lasanhaspec_perf (atual: %)', current_database();
    END IF;
END $$;

SET seed.n_users           = '5000';
SET seed.n_models          = '300';
SET seed.n_issues_approved = '3000';
SET seed.n_issues_other    = '400';
SET seed.n_vehicles        = '20000';
SET seed.n_comments        = '200000';
SET seed.n_votes           = '300000';
SET seed.n_occurrences     = '40000';

\ir seed_core.sql