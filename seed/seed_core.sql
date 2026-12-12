-- =========================================================================================
-- LasanhaSpec - seed_core.sql
-- Lógica central parametrizada via current_setting('seed.xxx'), determinística e set-based.
-- =========================================================================================

-- 0. TRAVA DE SEGURANÇA OBRIGATÓRIA
DO $$
BEGIN
    IF current_database() <> 'lasanhaspec_perf' THEN
        RAISE EXCEPTION 'Seed so roda no banco lasanhaspec_perf (atual: %)', current_database();
    END IF;
END $$;

\timing on

-- Semente determinística (mesma semente = mesmos dados gerados)
SELECT setseed(0.42);

-- Timestamp fixo de referência para reprodutibilidade total das datas (intervalo de 540 dias)
SET seed.ref_now = '2026-10-20 22:00:00';

-- Função auxiliar Zipf (inversa contínua da CDF):
-- Para s = 0.62:
--   - O item nº 1 fica sempre abaixo de ~10-15% (bem abaixo do teto de 20%).
--   - O top 20% dos itens concentra entre 75% e 85% das escolhas (Pareto 80/20).
CREATE OR REPLACE FUNCTION pg_temp.seed_zipf(n int, s numeric DEFAULT 1.15)
RETURNS int
LANGUAGE sql
VOLATILE
AS $$
    SELECT LEAST(
        n,
        GREATEST(
            1,
            floor(
                power(
                    1 + random() * (power(n + 1, 1 - s) - 1),
                    1 / (1 - s)
                )
            )::int
        )
    );
$$;

-- =========================================================================================
-- 1. USERS (n_users ROLE_USER + 1 ROLE_ADMIN)
-- Senha de todos: Senha@12345
-- =========================================================================================
INSERT INTO users (
    id, email, password, username, role, description, full_name, profile_images3key, profile_image_url
)
SELECT
    i AS id,
    'seed_user_' || i || '@loadtest.local' AS email,
    '$2a$10$OUj1cgUwadbz6iHwPubHj.8kjNf5tDNe7kJsT.939k7hX/o0qAB9K' AS password,
    'seed_user_' || i AS username,
    'ROLE_USER' AS role,
    'Entusiasta automotivo e membro da comunidade LasanhaSpec #' || i AS description,
    (ARRAY['Lucas','Gabriel','Mateus','Rafael','Gustavo','Felipe','Bruno','Diego','Thiago','Rodrigo','Carlos','André','Daniel','Eduardo','Henrique'])[1 + (i % 15)]
      || ' ' ||
    (ARRAY['Silva','Santos','Oliveira','Souza','Costa','Pereira','Ferreira','Almeida','Nascimento','Lima','Araújo','Ribeiro','Carvalho','Gomes','Martins'])[1 + ((i / 15) % 15)] AS full_name,
    NULL AS profile_images3key,
    NULL AS profile_image_url
FROM generate_series(1, current_setting('seed.n_users')::int) AS i;

INSERT INTO users (
    id, email, password, username, role, description, full_name, profile_images3key, profile_image_url
)
VALUES (
    current_setting('seed.n_users')::int + 1,
    'seed_admin@loadtest.local',
    '$2a$10$OUj1cgUwadbz6iHwPubHj.8kjNf5tDNe7kJsT.939k7hX/o0qAB9K',
    'seed_admin',
    'ROLE_ADMIN',
    'Administrador de testes de carga LasanhaSpec',
    'Admin LasanhaSpec',
    NULL,
    NULL
);

-- =========================================================================================
-- 2. VEHICLE_MODELS (40 carros-base reais expandidos para n_models variando o ano 2005-2024)
-- fipe_*_code sempre NULL para evitar chamadas externas ao market-service/FIPE.
-- =========================================================================================
WITH base_cars (
    idx, brand, model, engine_code, hp, torque, weight, disp, cyl, top_spd, accel,
    aspiration, fuel, drive, trans_type, trans_model, gears
) AS (
    VALUES
    (1,  'Volkswagen', 'Golf GTI',          'EA888 2.0 TSI',   220, 350, 1380, 2.0, 4, 244.0, 6.5,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'DUAL_CLUTCH',      'DSG',        6),
    (2,  'Volkswagen', 'Jetta TSI',         'EA888 2.0 TSI',   211, 280, 1410, 2.0, 4, 238.0, 7.2,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'DUAL_CLUTCH',      'DSG',        6),
    (3,  'Peugeot',    '206 1.6 16V',       'TU5JP4',          110, 147, 1050, 1.6, 4, 195.0, 9.8,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATIC',        'AL4',        4),
    (4,  'Peugeot',    '307 2.0 16V',       'EW10A',           151, 215, 1320, 2.0, 4, 205.0, 9.9,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATIC',        'AL4',        4),
    (5,  'Citroën',    'C4 Lounge THP',     'EP6CDTM 1.6 THP', 173, 240, 1395, 1.6, 4, 215.0, 8.8,  'TURBOCHARGED',        'FLEX',     'FWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (6,  'Peugeot',    '208 GT THP',        'EP6FDTM 1.6 THP', 173, 240, 1196, 1.6, 4, 222.0, 7.6,  'TURBOCHARGED',        'FLEX',     'FWD', 'MANUAL',           'MANUAL_6',   6),
    (7,  'Ford',       'Focus 2.0 Duratec', 'Duratec HE 2.0',  178, 221, 1370, 2.0, 4, 215.0, 8.9,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'DUAL_CLUTCH',      'POWERSHIFT', 6),
    (8,  'Ford',       'Fiesta 1.6 Sigma',  'Sigma 1.6 TiVCT', 128, 157, 1140, 1.6, 4, 190.0, 9.9,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'DUAL_CLUTCH',      'POWERSHIFT', 6),
    (9,  'Fiat',       'Marea Turbo',       'Fivetech 2.0 20V',182, 265, 1340, 2.0, 5, 223.0, 7.9,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'MANUAL',           'MANUAL_5',   5),
    (10, 'Fiat',       'Bravo T-Jet',       '1.4 16V T-Jet',   152, 207, 1340, 1.4, 4, 206.0, 8.7,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'MANUAL',           'MANUAL_6',   6),
    (11, 'Fiat',       'Punto T-Jet',       '1.4 16V T-Jet',   152, 207, 1230, 1.4, 4, 203.0, 8.4,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'MANUAL',           'MANUAL_5',   5),
    (12, 'Fiat',       'Stilo 1.8 8V',      'GM Familia I 1.8',114, 181, 1250, 1.8, 4, 190.0, 10.7, 'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATED_MANUAL', 'DUALOGIC',   5),
    (13, 'Volkswagen', 'Gol G5 1.6',        'EA111 1.6 VHT',   104, 153, 960,  1.6, 4, 190.0, 9.8,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATED_MANUAL', 'I_MOTION',   5),
    (14, 'Volkswagen', 'Fox 1.6 Prime',     'EA111 1.6 VHT',   104, 153, 1040, 1.6, 4, 187.0, 10.5, 'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATED_MANUAL', 'I_MOTION',   5),
    (15, 'Volkswagen', 'Up! TSI',           'EA211 1.0 TSI',   105, 165, 951,  1.0, 3, 184.0, 9.1,  'TURBOCHARGED',        'FLEX',     'FWD', 'MANUAL',           'MANUAL_5',   5),
    (16, 'Volkswagen', 'Polo GTS',          'EA211 1.4 TSI',   150, 250, 1214, 1.4, 4, 207.0, 8.4,  'TURBOCHARGED',        'FLEX',     'FWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (17, 'Chevrolet',  'Astra 2.0 MPFI',    'GM Familia II',   140, 193, 1180, 2.0, 4, 200.0, 9.1,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'MANUAL',           'MANUAL_5',   5),
    (18, 'Chevrolet',  'Vectra GT-X',       'GM Familia II',   140, 193, 1265, 2.0, 4, 195.0, 9.8,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (19, 'Chevrolet',  'Omega CD 3.8 V6',   'Ecotec 3.8 V6',   200, 304, 1570, 3.8, 6, 215.0, 9.0,  'NATURALLY_ASPIRATED', 'GASOLINE', 'RWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (20, 'Chevrolet',  'Meriva 1.8',        'GM Familia I 1.8',114, 174, 1220, 1.8, 4, 182.0, 11.2, 'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATED_MANUAL', 'EASYTRONIC', 5),
    (21, 'Chevrolet',  'Cruze 1.4 Turbo',   'Ecotec 1.4 Turbo',153, 240, 1321, 1.4, 4, 214.0, 8.5,  'TURBOCHARGED',        'FLEX',     'FWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (22, 'Chevrolet',  'Onix 1.0 Turbo',    'CSS Prime 1.0T',  116, 165, 1075, 1.0, 3, 187.0, 10.1, 'TURBOCHARGED',        'FLEX',     'FWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (23, 'Honda',      'Civic Si',          'K20Z3 2.0 i-VTEC',192, 188, 1322, 2.0, 4, 215.0, 7.9,  'NATURALLY_ASPIRATED', 'GASOLINE', 'FWD', 'MANUAL',           'MANUAL_6',   6),
    (24, 'Honda',      'Civic Touring',     'L15B7 1.5 Turbo', 173, 220, 1326, 1.5, 4, 208.0, 8.6,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'CVT',              'CVT_HONDA',  7),
    (25, 'Honda',      'Fit 1.5 EX',        'L15A i-VTEC',     116, 145, 1084, 1.5, 4, 175.0, 11.5, 'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'CVT',              'CVT_HONDA',  7),
    (26, 'Toyota',     'Corolla XEi 2.0',   '3ZR-FBE 2.0',     154, 203, 1315, 2.0, 4, 199.0, 9.6,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'CVT',              'CVT_JATCO',  7),
    (27, 'Nissan',     'Sentra 2.0 SL',     'MR20DE 2.0',      140, 196, 1335, 2.0, 4, 190.0, 10.1, 'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'CVT',              'CVT_JATCO',  6),
    (28, 'Mitsubishi', 'Lancer GT 2.0',     '4B11 2.0 16V',    160, 200, 1380, 2.0, 4, 198.0, 9.8,  'NATURALLY_ASPIRATED', 'GASOLINE', 'FWD', 'CVT',              'CVT_JATCO',  6),
    (29, 'Subaru',     'Impreza WRX 2.5',   'EJ255 2.5 Turbo', 265, 343, 1470, 2.5, 4, 240.0, 5.8,  'TURBOCHARGED',        'GASOLINE', 'AWD', 'MANUAL',           'MANUAL_5',   5),
    (30, 'BMW',        '320i F30',          'N20B20 2.0 Twin', 184, 270, 1425, 2.0, 4, 235.0, 7.3,  'TURBOCHARGED',        'FLEX',     'RWD', 'AUTOMATIC',        'ZF_8HP',     8),
    (31, 'BMW',        '335i E90',          'N54B30 3.0 Bi-T', 306, 400, 1610, 3.0, 6, 250.0, 5.6,  'TURBOCHARGED',        'GASOLINE', 'RWD', 'AUTOMATIC',        'ZF_8HP',     8),
    (32, 'BMW',        '118i F20',          'N13B16 1.6 Turbo',170, 250, 1370, 1.6, 4, 222.0, 7.5,  'TURBOCHARGED',        'GASOLINE', 'RWD', 'AUTOMATIC',        'ZF_8HP',     8),
    (33, 'Audi',       'A3 Sedan 1.8 TFSI', 'EA888 1.8 TFSI',  180, 250, 1295, 1.8, 4, 235.0, 7.2,  'TURBOCHARGED',        'GASOLINE', 'FWD', 'DUAL_CLUTCH',      'DSG',        7),
    (34, 'Audi',       'A4 2.0 TFSI',       'EA888 2.0 TFSI',  211, 350, 1510, 2.0, 4, 240.0, 6.9,  'TURBOCHARGED',        'GASOLINE', 'AWD', 'DUAL_CLUTCH',      'DSG',        7),
    (35, 'Audi',       'S4 3.0 TFSI',       'EA837 3.0 V6 SC', 333, 440, 1725, 3.0, 6, 250.0, 5.1,  'SUPERCHARGED',        'GASOLINE', 'AWD', 'DUAL_CLUTCH',      'DSG',        7),
    (36, 'Mercedes',   'C180 Kompressor',   'M271 1.8 SC',     156, 230, 1485, 1.8, 4, 223.0, 9.5,  'SUPERCHARGED',        'GASOLINE', 'RWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (37, 'Renault',    'Sandero RS 2.0',    'F4R 2.0 16V',     150, 205, 1161, 2.0, 4, 202.0, 8.0,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'MANUAL',           'MANUAL_6',   6),
    (38, 'Renault',    'Clio 1.6 16V',      'K4M 1.6 16V',     115, 157, 985,  1.6, 4, 195.0, 9.2,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'MANUAL',           'MANUAL_5',   5),
    (39, 'Hyundai',    'HB20 1.6 Comfort',  'Gamma 1.6 16V',   128, 162, 1040, 1.6, 4, 189.0, 9.3,  'NATURALLY_ASPIRATED', 'FLEX',     'FWD', 'AUTOMATIC',        'AISIN_AT6',  6),
    (40, 'Volkswagen', 'Amarok V6 TDI',     'EA897 3.0 V6 TDI',258, 580, 2185, 3.0, 6, 190.0, 7.4,  'TURBOCHARGED',        'DIESEL',   'AWD', 'AUTOMATIC',        'ZF_8HP',     8)
)
INSERT INTO vehicle_models (
    id, aspiration_type, brand, engine_code, factory_horsepower, factory_torque, model, year,
    factory_weight, acceleration0to100, cylinder_count, displacement, drive_type, fuel_type,
    gear_count, top_speed, transmission_model, transmission_type,
    fipe_brand_code, fipe_model_code, fipe_year_code
)
SELECT
    m AS id,
    b.aspiration AS aspiration_type,
    b.brand,
    b.engine_code,
    b.hp AS factory_horsepower,
    b.torque AS factory_torque,
    b.model,
    2005 + ((m - 1) / 40 + (m % 15)) % 20 AS year,
    b.weight AS factory_weight,
    b.accel AS acceleration0to100,
    b.cyl AS cylinder_count,
    b.disp AS displacement,
    b.drive AS drive_type,
    b.fuel AS fuel_type,
    b.gears AS gear_count,
    b.top_spd AS top_speed,
    b.trans_model AS transmission_model,
    b.trans_type AS transmission_type,
    NULL AS fipe_brand_code,
    NULL AS fipe_model_code,
    NULL AS fipe_year_code
FROM generate_series(1, current_setting('seed.n_models')::int) AS m
JOIN base_cars b ON b.idx = 1 + ((m - 1) % 40);
-- =========================================================================================
-- 3. USER_VEHICLES (n_vehicles, garantindo 1 a 5 veículos por usuário e Zipf no modelo)
-- Dividimos os usuários em 5 faixas: 2, 3, 5, 5, 5 veículos (média 4.0 * n_users = n_vehicles),
-- garantindo que todo usuário tenha entre 1 e 5 veículos (nunca mais de 5).
-- =========================================================================================
WITH user_slots AS (
    SELECT
        u AS user_id,
        gs AS slot_num
    FROM generate_series(1, current_setting('seed.n_users')::int) AS u
    CROSS JOIN LATERAL generate_series(
        1,
        CASE (u - 1) % 5
            WHEN 0 THEN 2
            WHEN 1 THEN 3
            WHEN 2 THEN 5
            WHEN 3 THEN 5
            ELSE 5
        END
    ) AS gs
    ORDER BY u, gs
    LIMIT current_setting('seed.n_vehicles')::int
),
numbered_slots AS (
    SELECT
        row_number() OVER (ORDER BY user_id, slot_num) AS id,
        user_id,
        slot_num,
        pg_temp.seed_zipf(current_setting('seed.n_models')::int) AS model_id,
        random() AS r_active,
        (random() * 0.40 - 0.20) AS delta_hp,
        (random() * 0.40 - 0.20) AS delta_tq,
        (random() * 0.20 - 0.10) AS delta_wt
    FROM user_slots
)
INSERT INTO user_vehicles (
    id, active, nickname, user_id, vehicle_catalog_model_id,
    current_horse_power, current_torque, current_weight
)
SELECT
    ns.id,
    (ns.r_active < 0.95) AS active,
    LEFT(
        (ARRAY[
            'Lasanha Mansa','Projeto Track','Daily Turbo','Barca Francesa','Foguetinho',
            'Marea de Família','Dor de Cabeça','Stage 2 Limpo','Carro de Fim de Semana','Xodó da Garagem',
            'Turbão de Padaria','Aspirado Raiz','Projeto Infinito','Terror do Mecânico','Só Vai na Fé'
        ])[1 + ((ns.id - 1) % 15)] || ' #' || ns.id,
        30
    ) AS nickname,
    ns.user_id,
    ns.model_id AS vehicle_catalog_model_id,
    GREATEST(50, round(vm.factory_horsepower * (1.0 + ns.delta_hp))::int) AS current_horse_power,
    GREATEST(70, round(vm.factory_torque * (1.0 + ns.delta_tq))::int) AS current_torque,
    GREATEST(700, round(vm.factory_weight * (1.0 + ns.delta_wt))::int) AS current_weight
FROM numbered_slots ns
JOIN vehicle_models vm ON vm.id = ns.model_id;

-- =========================================================================================
-- 4. VEHICLE_IMAGES (~85% dos veículos com 1 a 4 imagens; EXATAMENTE 1 primary_image = true)
-- =========================================================================================
WITH veh_img_plan AS (
    SELECT
        uv.id AS user_vehicle_id,
        CASE
            WHEN random() < 0.85 THEN 1 + floor(random() * 4)::int
            ELSE 0
        END AS n_imgs
    FROM user_vehicles uv
)
INSERT INTO vehicle_images (
    id, image_url, primary_image, user_vehicle_id, s3key
)
SELECT
    row_number() OVER (ORDER BY p.user_vehicle_id, img_idx) AS id,
    'https://seed.invalid/vehicles/' || p.user_vehicle_id || '/' || img_idx || '.jpg' AS image_url,
    (img_idx = 1) AS primary_image,
    p.user_vehicle_id,
    'seed/vehicles/' || p.user_vehicle_id || '/' || img_idx || '.jpg' AS s3key
FROM veh_img_plan p
CROSS JOIN LATERAL generate_series(1, p.n_imgs) AS img_idx
WHERE p.n_imgs > 0;

-- =========================================================================================
-- 5. CHRONIC_ISSUES (n_issues_approved APPROVED + n_issues_other PENDING/REJECTED/IN_REVIEW)
-- Issues APPROVED sorteiam seed_zipf(floor(n_models * 0.75)::int), sem empilhar no corte
-- e deixando pelo menos 25% dos modelos sem nenhum issue aprovado.
-- =========================================================================================
WITH issue_templates (
    cat_idx, category, title_tpl, desc_tpl
) AS (
    VALUES
    (1, 'MOTOR',        'Consumo excessivo de óleo e falha no tensor da corrente',
        'Relato recorrente de baixa no nível de óleo antes do intervalo de troca e ruído metálico na partida a frio devido à perda de pressão no tensor hidráulico.'),
    (2, 'SUSPENSION',   'Folga prematura nas buchas da bandeja e bieletas dianteiras',
        'Barulho seco ao passar em pisos irregulares ou lombadas, causado pelo rompimento precoce das buchas de borracha da balança dianteira.'),
    (3, 'COOLING',      'Vazamento crônico na carcaça da válvula termostática plástica',
        'Trinca por fadiga térmica na carcaça plástica da válvula termostática, gerando perda gradual de fluido de arrefecimento e risco de superaquecimento.'),
    (4, 'TRANSMISSION', 'Trancos nas trocas de marcha e falha nos solenoides de pressão',
        'Câmbio apresenta trancos fortes entre 2ª e 3ª marchas quando quente e entra em modo de emergência por queda de pressão nos solenoides.'),
    (5, 'ELECTRICAL',   'Falha intermitente nas bobinas de ignição e módulo de injeção',
        'Corte de ignição sob carga média/alta acompanhado de luz de injeção acesa no painel e falha de cilindro detectada via scanner OBD2.'),
    (6, 'BODYWORK',     'Infiltração de água pelas borrachas de vedação e drenos do teto',
        'Entupimento crônico dos drenos superiores causando acúmulo de umidade no assoalho e oxidação prematura nos conectores sob o carpete.'),
    (7, 'BRAKES',       'Empenamento precoce dos discos dianteiros e fadiga em frenagens',
        'Vibração intensa no volante ao frear acima de 90 km/h devido ao superaquecimento e empenamento dos discos ventilados originais.'),
    (8, 'TURBO',        'Folga na haste da wastegate e perda de pressão de sobrealimentação',
        'Ruído de chocalho metálico na desaceleração e perda de pressão de turbo em baixas rotações por desgaste no pino da válvula wastegate.'),
    (9, 'FUEL_SYSTEM',  'Falha na bomba de alta pressão (HPFP) e bicos injetores travados',
        'Dificuldade na partida a frio, marcha lenta instável e perda severa de potência em alta rotação causada por queda de pressão na linha de combustível.')
),
raw_issues AS (
    SELECT
        i AS id,
        CASE
            WHEN i <= current_setting('seed.n_issues_approved')::int THEN
                pg_temp.seed_zipf(floor(current_setting('seed.n_models')::int * 0.75)::int)
            ELSE
                pg_temp.seed_zipf(current_setting('seed.n_models')::int)
        END AS model_id,
        1 + ((i - 1) % 9) AS cat_idx,
        CASE
            WHEN i <= current_setting('seed.n_issues_approved')::int THEN 'APPROVED'
            ELSE
                CASE
                    WHEN (i - current_setting('seed.n_issues_approved')::int)
                         <= round(current_setting('seed.n_issues_other')::int * 0.60)::int THEN 'PENDING'
                    WHEN (i - current_setting('seed.n_issues_approved')::int)
                         <= round(current_setting('seed.n_issues_other')::int * 0.85)::int THEN 'REJECTED'
                    ELSE 'IN_REVIEW'
                END
        END AS status,
        CASE
            WHEN (i % 20) IN (0, 1, 2) THEN 'LOW'
            WHEN (i % 20) IN (3, 4, 5, 6, 7, 8, 9, 10) THEN 'MEDIUM'
            WHEN (i % 20) IN (11, 12, 13, 14, 15, 16) THEN 'HIGH'
            ELSE 'CRITICAL'
        END AS severity,
        (ARRAY['DIY', 'INTERMEDIATE', 'PROFESSIONAL'])[1 + (i % 3)] AS repair_complexity,
        (500 + (i % 25) * 200) AS cost_min,
        (500 + (i % 25) * 200) + (800 + (i % 15) * 350) AS cost_max,
        (20000 + (i % 12) * 5000) AS millage_min,
        (20000 + (i % 12) * 5000) + (30000 + (i % 10) * 5000) AS millage_max,
        (current_setting('seed.ref_now')::timestamp
            - ((60 + floor(random() * 480)) || ' days')::interval
            - (floor(random() * 86400) || ' seconds')::interval) AS created_at
    FROM generate_series(
        1,
        current_setting('seed.n_issues_approved')::int + current_setting('seed.n_issues_other')::int
    ) AS i
)
INSERT INTO chronic_issues (
    id, affected_engines, affected_years, cost_max, cost_min, created_at, created_by_user_id,
    description, issue_category, millage_max, millage_min,
    not_useful_votes, occurrences, repair_complexity, severity, status, title,
    useful_votes, vehicle_catalog_model_id
)
SELECT
    ri.id,
    vm.engine_code AS affected_engines,
    (vm.year - 2)::text || '-' || (vm.year + 2)::text AS affected_years,
    ri.cost_max,
    ri.cost_min,
    ri.created_at,
    COALESCE(
        owner_pick.user_id,
        CASE
            WHEN ri.status = 'APPROVED' THEN current_setting('seed.n_users')::int + 1
            ELSE 1 + (ri.id % current_setting('seed.n_users')::int)
        END
    ) AS created_by_user_id,
    t.desc_tpl || ' (Ref. caso #' || ri.id || ' no modelo ' || vm.brand || ' ' || vm.model || ').' AS description,
    t.category AS issue_category,
    ri.millage_max,
    ri.millage_min,
    0 AS not_useful_votes,
    0 AS occurrences,
    ri.repair_complexity,
    ri.severity,
    ri.status,
    t.title_tpl || ' [' || vm.engine_code || ' #' || ri.id || ']' AS title,
    0 AS useful_votes,
    ri.model_id AS vehicle_catalog_model_id
FROM raw_issues ri
JOIN vehicle_models vm ON vm.id = ri.model_id
JOIN issue_templates t ON t.cat_idx = ri.cat_idx
LEFT JOIN LATERAL (
    SELECT uv.user_id
    FROM user_vehicles uv
    WHERE uv.vehicle_catalog_model_id = ri.model_id
    ORDER BY (uv.id + ri.id) % 997
    LIMIT 1
) owner_pick ON true;
-- =========================================================================================
-- 5.1. CHRONIC_ISSUES_SYMPTOMS (1 a 4 sintomas por issue)
-- =========================================================================================
INSERT INTO chronic_issues_symptoms (chronic_issues_id, symptoms)
SELECT
    ci.id AS chronic_issues_id,
    (ARRAY[
        'Luz de anomalia da injeção (EPC/Check Engine) acesa no painel',
        'Ruído metálico na fase fria do motor nos primeiros segundos',
        'Perda perceptível de torque em retomadas de velocidade',
        'Vibração excessiva transmitida para a cabine em marcha lenta',
        'Consumo elevado de fluido ou óleo acima do especificado no manual',
        'Trancos ou hesitação durante a troca de marchas sob carga'
    ])[1 + ((ci.id + s_idx) % 6)] AS symptoms
FROM chronic_issues ci
CROSS JOIN LATERAL generate_series(1, 1 + (ci.id % 4)) AS s_idx;

-- =========================================================================================
-- 5.2. CHRONIC_ISSUE_PREVENTIVE_MAINTENANCE (0 a 3 itens por issue)
-- =========================================================================================
INSERT INTO chronic_issue_preventive_maintenance (chronic_issues_id, preventive_maintenance)
SELECT
    ci.id AS chronic_issues_id,
    (ARRAY[
        'Reduzir o intervalo de troca de óleo para 5.000 km ou 6 meses usando norma sintética correta',
        'Inspecionar preventivamente mangueiras, conexões e carcaça termostática a cada 20.000 km',
        'Substituir fluido da transmissão automática a cada 40.000 km com equipamento de fluxo',
        'Utilizar apenas combustível de procedência e verificar pressão da linha regularmente'
    ])[1 + ((ci.id + p_idx) % 4)] AS preventive_maintenance
FROM chronic_issues ci
CROSS JOIN LATERAL generate_series(1, ci.id % 4) AS p_idx
WHERE (ci.id % 4) > 0;

-- =========================================================================================
-- 6. ISSUE_VOTES (n_votes apenas em issues APPROVED, respeitando UNIQUE(issue_id, user_id))
-- Gera 3x candidatos com seed_zipf, deduplica por (issue_id, user_id) e aplica LIMIT n_votes.
-- =========================================================================================
WITH vote_candidates AS (
    SELECT
        g AS seq,
        pg_temp.seed_zipf(current_setting('seed.n_issues_approved')::int) AS issue_id,
        1 + floor(random() * current_setting('seed.n_users')::int)::int AS user_id
    FROM generate_series(1, current_setting('seed.n_votes')::int * 3) AS g
),
dedup_votes AS (
    SELECT DISTINCT ON (issue_id, user_id)
        seq,
        issue_id,
        user_id
    FROM vote_candidates
    ORDER BY issue_id, user_id, seq
),
selected_votes AS (
    SELECT
        row_number() OVER (ORDER BY seq) AS id,
        issue_id,
        user_id
    FROM dedup_votes
    ORDER BY seq
    LIMIT current_setting('seed.n_votes')::int
)
INSERT INTO issue_votes (id, user_id, vote_type, issue_id)
SELECT
    sv.id,
    sv.user_id,
    CASE WHEN (sv.id % 4) = 0 THEN 'NOT_USEFUL' ELSE 'USEFUL' END AS vote_type,
    sv.issue_id
FROM selected_votes sv;

-- =========================================================================================
-- 7. ISSUE_OCCURRENCES (n_occurrences em issues APPROVED)
-- Em vez de produto cartesiano completo (que poderia explodir no perfil grande),
-- sorteamos 3x candidatos via seed_zipf(n_issues_approved) e pareamos de forma determinística
-- com um veículo do MESMO vehicle_catalog_model_id do issue, deduplicando (issue_id, user_vehicle_id).
-- =========================================================================================
WITH model_vehicles AS (
    SELECT
        vehicle_catalog_model_id AS model_id,
        array_agg(id ORDER BY id) AS veh_ids,
        COUNT(*)::int AS veh_cnt
    FROM user_vehicles
    GROUP BY vehicle_catalog_model_id
),
occ_candidates AS (
    SELECT
        g AS seq,
        pg_temp.seed_zipf(current_setting('seed.n_issues_approved')::int) AS issue_id,
        random() AS r_veh
    FROM generate_series(1, current_setting('seed.n_occurrences')::int * 3) AS g
),
resolved_occ AS (
    SELECT
        oc.seq,
        ci.id AS issue_id,
        mv.veh_ids[1 + floor(oc.r_veh * mv.veh_cnt)::int] AS user_vehicle_id,
        ci.created_at AS issue_created_at,
        ci.millage_min,
        ci.millage_max,
        ci.cost_min,
        ci.cost_max
    FROM occ_candidates oc
    JOIN chronic_issues ci ON ci.id = oc.issue_id AND ci.status = 'APPROVED'
    JOIN model_vehicles mv ON mv.model_id = ci.vehicle_catalog_model_id
),
dedup_occ AS (
    SELECT DISTINCT ON (issue_id, user_vehicle_id)
        seq,
        issue_id,
        user_vehicle_id,
        issue_created_at,
        millage_min,
        millage_max,
        cost_min,
        cost_max
    FROM resolved_occ
    ORDER BY issue_id, user_vehicle_id, seq
),
picked_occurrences AS (
    SELECT
        row_number() OVER (ORDER BY seq) AS id,
        issue_id,
        user_vehicle_id,
        issue_created_at,
        millage_min,
        millage_max,
        cost_min,
        cost_max
    FROM dedup_occ
    ORDER BY seq
    LIMIT current_setting('seed.n_occurrences')::int
)
INSERT INTO issue_occurrences (
    id, created_at, description, millage_at_occurrence, repair_cost, updated_at, issue_id, user_vehicle_id
)
SELECT
    po.id,
    LEAST(
        current_setting('seed.ref_now')::timestamp - interval '1 hour',
        po.issue_created_at + ((1 + (po.id % 45)) || ' days')::interval
    ) AS created_at,
    'Ocorrência registrada na oficina parceira (OS #' || po.id || ') com substituição de componentes.' AS description,
    (po.millage_min + ((po.id * 137) % GREATEST(1, po.millage_max - po.millage_min)))::double precision AS millage_at_occurrence,
    (po.cost_min + ((po.id * 89) % GREATEST(1, po.cost_max - po.cost_min)))::double precision AS repair_cost,
    LEAST(
        current_setting('seed.ref_now')::timestamp,
        po.issue_created_at + ((2 + (po.id % 45)) || ' days')::interval
    ) AS updated_at,
    po.issue_id,
    po.user_vehicle_id
FROM picked_occurrences po;

-- =========================================================================================
-- 8. COMMENTS (n_comments apenas em issues APPROVED: 70% raiz + 30% respostas do MESMO issue)
-- Respostas usam LEAST(parent.created_at + intervalo, ref_now) garantindo coerência temporal.
-- =========================================================================================
WITH root_comments_gen AS (
    SELECT
        c_id AS id,
        pg_temp.seed_zipf(current_setting('seed.n_issues_approved')::int) AS issue_id,
        1 + floor(random() * current_setting('seed.n_users')::int)::int AS user_id
    FROM generate_series(1, round(current_setting('seed.n_comments')::int * 0.70)::int) AS c_id
)
INSERT INTO comments (id, content, created_at, user_id, issue_id, parent_comment_id)
SELECT
    rc.id,
    (ARRAY[
        'Passei exatamente por esse problema no meu carro aos 65 mil km. A troca preventiva salvou o motor!',
        'Excelente relato! Meu mecânico confirmou que essa peça original tem desgaste prematuro mesmo.',
        'Alguém sabe informar se a peça revisada da concessionária resolve em definitivo ou volta a dar problema?',
        'No meu caso o sintoma começou bem leve na partida a frio e depois agravou. Vale ficar atento.',
        'Fiz o reparo mês passado e gastei dentro dessa faixa de preço informada. Recomendo usar peça genuína.',
        'Muito útil para quem está pensando em comprar esse modelo usado, já incluí no checklist de pré-compra!'
    ])[1 + (rc.id % 6)] || ' [Comentário #' || rc.id || ']' AS content,
    LEAST(
        current_setting('seed.ref_now')::timestamp - interval '2 hours',
        ci.created_at
            + ((1 + (rc.id % 25)) || ' days')::interval
            + ((rc.id % 3600) || ' seconds')::interval
    ) AS created_at,
    rc.user_id,
    rc.issue_id,
    NULL AS parent_comment_id
FROM root_comments_gen rc
JOIN chronic_issues ci ON ci.id = rc.issue_id;

WITH reply_gen AS (
    SELECT
        c_id AS id,
        1 + floor(random() * round(current_setting('seed.n_comments')::int * 0.70)::int)::int AS parent_id,
        1 + floor(random() * current_setting('seed.n_users')::int)::int AS user_id
    FROM generate_series(
        round(current_setting('seed.n_comments')::int * 0.70)::int + 1,
        current_setting('seed.n_comments')::int
    ) AS c_id
)
INSERT INTO comments (id, content, created_at, user_id, issue_id, parent_comment_id)
SELECT
    rg.id,
    (ARRAY[
        'Concordo totalmente! Fiz o mesmo procedimento na minha oficina de confiança e ficou zero.',
        'Boa dica! A peça atualizada tem código final diferente e aguenta muito mais quilometragem.',
        'Obrigado pelo relato detalhado, vou pedir para o mecânico revisar isso na próxima revisão.',
        'Comigo aconteceu igualzinho, sorte que identifiquei antes de causar um prejuízo maior.'
    ])[1 + (rg.id % 4)] || ' [Resposta #' || rg.id || ']' AS content,
    LEAST(
        current_setting('seed.ref_now')::timestamp,
        parent_c.created_at
            + ((1 + (rg.id % 15)) || ' days')::interval
            + ((60 + (rg.id % 7200)) || ' seconds')::interval
    ) AS created_at,
    rg.user_id,
    parent_c.issue_id,
    parent_c.id AS parent_comment_id
FROM reply_gen rg
JOIN comments parent_c ON parent_c.id = rg.parent_id;

-- =========================================================================================
-- 8.5. VERIFICAÇÃO DE CONTAGEM EXATA (RAISE EXCEPTION se faltar qualquer registro)
-- =========================================================================================
DO $$
DECLARE
    v_users       bigint;
    v_models      bigint;
    v_vehicles    bigint;
    v_issues_app  bigint;
    v_issues_oth  bigint;
    v_votes       bigint;
    v_occurrences bigint;
    v_comments    bigint;
BEGIN
    SELECT COUNT(*) INTO v_users FROM users;
    IF v_users <> (current_setting('seed.n_users')::bigint + 1) THEN
        RAISE EXCEPTION 'Contagem de users (%) difere do esperado (%)', v_users, current_setting('seed.n_users')::bigint + 1;
    END IF;

    SELECT COUNT(*) INTO v_models FROM vehicle_models;
    IF v_models <> current_setting('seed.n_models')::bigint THEN
        RAISE EXCEPTION 'Contagem de vehicle_models (%) difere do esperado (%)', v_models, current_setting('seed.n_models')::bigint;
    END IF;

    SELECT COUNT(*) INTO v_vehicles FROM user_vehicles;
    IF v_vehicles <> current_setting('seed.n_vehicles')::bigint THEN
        RAISE EXCEPTION 'Contagem de user_vehicles (%) difere do esperado (%)', v_vehicles, current_setting('seed.n_vehicles')::bigint;
    END IF;

    SELECT COUNT(*) FILTER (WHERE status = 'APPROVED'),
           COUNT(*) FILTER (WHERE status <> 'APPROVED')
      INTO v_issues_app, v_issues_oth
      FROM chronic_issues;
    IF v_issues_app <> current_setting('seed.n_issues_approved')::bigint OR v_issues_oth <> current_setting('seed.n_issues_other')::bigint THEN
        RAISE EXCEPTION 'Contagem de chronic_issues (approved=%, other=%) difere do esperado (%, %)',
            v_issues_app, v_issues_oth, current_setting('seed.n_issues_approved'), current_setting('seed.n_issues_other');
    END IF;

    SELECT COUNT(*) INTO v_votes FROM issue_votes;
    IF v_votes <> current_setting('seed.n_votes')::bigint THEN
        RAISE EXCEPTION 'Contagem de issue_votes (%) menor que n_votes (%)', v_votes, current_setting('seed.n_votes')::bigint;
    END IF;

    SELECT COUNT(*) INTO v_occurrences FROM issue_occurrences;
    IF v_occurrences <> current_setting('seed.n_occurrences')::bigint THEN
        RAISE EXCEPTION 'Contagem de issue_occurrences (%) menor que n_occurrences (%)', v_occurrences, current_setting('seed.n_occurrences')::bigint;
    END IF;

    SELECT COUNT(*) INTO v_comments FROM comments;
    IF v_comments <> current_setting('seed.n_comments')::bigint THEN
        RAISE EXCEPTION 'Contagem de comments (%) menor que n_comments (%)', v_comments, current_setting('seed.n_comments')::bigint;
    END IF;
END $$;

-- =========================================================================================
-- 9. RECÁLCULO DOS CONTADORES DESNORMALIZADOS EM CHRONIC_ISSUES
-- =========================================================================================
WITH vote_agg AS (
    SELECT
        issue_id,
        COUNT(*) FILTER (WHERE vote_type = 'USEFUL')::int AS u_votes,
        COUNT(*) FILTER (WHERE vote_type = 'NOT_USEFUL')::int AS nu_votes
    FROM issue_votes
    GROUP BY issue_id
),
occ_agg AS (
    SELECT
        issue_id,
        COUNT(*)::int AS occ_cnt
    FROM issue_occurrences
    GROUP BY issue_id
)
UPDATE chronic_issues ci
SET
    useful_votes     = COALESCE(v.u_votes, 0),
    not_useful_votes = COALESCE(v.nu_votes, 0),
    occurrences      = COALESCE(o.occ_cnt, 0)
FROM (SELECT id FROM chronic_issues) all_ci
LEFT JOIN vote_agg v ON v.issue_id = all_ci.id
LEFT JOIN occ_agg  o ON o.issue_id = all_ci.id
WHERE ci.id = all_ci.id;

-- =========================================================================================
-- 10. AJUSTE DE TODAS AS SEQUENCES (pg_get_serial_sequence)
-- =========================================================================================
SELECT setval(pg_get_serial_sequence('users', 'id'),             COALESCE((SELECT MAX(id) FROM users), 1), true);
SELECT setval(pg_get_serial_sequence('vehicle_models', 'id'),    COALESCE((SELECT MAX(id) FROM vehicle_models), 1), true);
SELECT setval(pg_get_serial_sequence('user_vehicles', 'id'),     COALESCE((SELECT MAX(id) FROM user_vehicles), 1), true);
SELECT setval(pg_get_serial_sequence('vehicle_images', 'id'),    COALESCE((SELECT MAX(id) FROM vehicle_images), 1), true);
SELECT setval(pg_get_serial_sequence('chronic_issues', 'id'),    COALESCE((SELECT MAX(id) FROM chronic_issues), 1), true);
SELECT setval(pg_get_serial_sequence('comments', 'id'),          COALESCE((SELECT MAX(id) FROM comments), 1), true);
SELECT setval(pg_get_serial_sequence('issue_occurrences', 'id'), COALESCE((SELECT MAX(id) FROM issue_occurrences), 1), true);
SELECT setval(pg_get_serial_sequence('issue_votes', 'id'),       COALESCE((SELECT MAX(id) FROM issue_votes), 1), true);

-- =========================================================================================
-- 11. ATUALIZAÇÃO DE ESTATÍSTICAS DO PLANNER
-- =========================================================================================
ANALYZE;

