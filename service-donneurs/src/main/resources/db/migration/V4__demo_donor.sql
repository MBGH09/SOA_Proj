-- The donor login maps the Gateway subject to DEMO_DONOR_ID (default 1). Keep a
-- real row so the donor area works on a deployment that does not load the demo
-- fixtures. The demo seed (db/demo) may already provide donors, in which case
-- this migration leaves them untouched.
INSERT INTO donneur (cin, nom, prenom, date_naissance, poids_kg, groupe_sanguin, ville, telephone, premier_don)
SELECT '00000001', 'Demo', 'Donneur', DATE '1990-01-01', 70, 'O_POS', 'Tunis', '00000000', TRUE
WHERE NOT EXISTS (SELECT 1 FROM donneur);
