-- =========================================================
-- LasanhaSpec - seed_small.sql (Perfil Pequeno)
-- =========================================================
DO $$
BEGIN
    IF current_database() <> 'lasanhaspec_perf' THEN
        RAISE EXCEPTION 'Seed so roda no banco lasanhaspec_perf (atual: %)', current_database();
    END IF;
END $$;

SET seed.n_users           = '500';
SET seed.n_models          = '100';
SET seed.n_issues_approved = '300';
SET seed.n_issues_other    = '40';
SET seed.n_vehicles        = '2000';
SET seed.n_comments        = '20000';
SET seed.n_votes           = '30000';
SET seed.n_occurrences     = '4000';

\ir seed_core.sql