-- =============================================================
-- V7 – Reconcile seeded fixtures already processed before V6
-- =============================================================
-- V6 credits the in-flight stock of four seed fixtures:
--   * reservations dem-hbs-003 / dem-hk-002  → en_transit += quantite
--   * prelevements don-seed-004 / don-seed-005 → en_qualification += 1
-- but it only matches rows still in APPROVISIONNEMENT_COMMANDE /
-- QUALIFICATION_EN_COURS.
--
-- On a database where DeliverySimulatorJob / QualificationSimulatorJob
-- processed those fixtures before V6 was deployed, the rows were already
-- LIVREE / QUALIFIE when V6 ran. The old simulators found en_transit = 0
-- and en_qualification = 0, moved no pouch, and still advanced the status.
-- V6's guard then skipped them, so the delivered reservations never reached
-- `reserve` (S4-06) and the qualified donations never reached `disponible`
-- (S4-08).
--
-- This migration repairs exactly that state. The guard `updated_at` older
-- than V6's deployment time separates the two upgrade paths:
--   * row already LIVREE/QUALIFIE when V6 ran  → updated_at < V6 installed_on,
--     the stock was never credited, so credit it now;
--   * V6 credited the in-flight stock itself (row was still in flight when it
--     ran) and the simulator consumed it afterwards → updated_at is after V6
--     installed_on, so nothing is touched and no stock is counted twice.
-- On a fresh database both migrations run before the simulators start: the
-- rows are still in flight here, so these statements match nothing and V6's
-- credit is consumed by the jobs as usual.
-- =============================================================

-- Delivered orders whose en_transit was never recorded: pouches go straight
-- to reserved stock, as DeliverySimulatorJob would have done.
UPDATE stock_niveau s
   SET reserve = s.reserve + r.quantite
  FROM reservation r
 WHERE r.demande_id IN ('dem-hbs-003', 'dem-hk-002')
   AND r.statut = 'LIVREE'
   AND s.lieu_id        = r.lieu_id
   AND s.groupe_sanguin = r.groupe_sanguin
   AND s.composant      = r.composant
   AND r.updated_at < (SELECT installed_on
                         FROM flyway_schema_history
                        WHERE version = '6' AND success);

-- Qualified donations whose en_qualification was never recorded: one pouch
-- per component goes straight to available stock, as QualificationSimulatorJob
-- would have done.
UPDATE stock_niveau s
   SET disponible = s.disponible + 1
  FROM prelevement p
 WHERE p.don_id IN ('don-seed-004', 'don-seed-005')
   AND p.statut = 'QUALIFIE'
   AND s.lieu_id        = p.centre_id
   AND s.groupe_sanguin = p.groupe_sanguin
   AND s.composant IN ('CGR', 'PLASMA', 'PLAQUETTES')
   AND p.updated_at < (SELECT installed_on
                         FROM flyway_schema_history
                        WHERE version = '6' AND success);
