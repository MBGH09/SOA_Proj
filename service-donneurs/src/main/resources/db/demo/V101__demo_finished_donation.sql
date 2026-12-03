-- One finished donation with the reference certificate shared by the CNTS and
-- stock seeds, so the donor area shows an issued certificate without running a
-- whole visit. Guarded so a database that already has the certificate is left
-- untouched.
INSERT INTO don (donneur_id, centre_id, etape, decision, statut_synchro,
                 numero_don_national, certificat_statut, numero_certificat, date_certificat)
SELECT d.id, c.id, 'TERMINE', 'APTE', 'SYNCHRONISE',
       'DN-2026-000001', 'EMIS', 'CERT-2026-000001', DATE '2026-11-01'
FROM donneur d
JOIN centre c ON c.nom = 'CRTS Sfax'
WHERE d.cin = '00000001'
  AND NOT EXISTS (SELECT 1 FROM don WHERE numero_certificat = 'CERT-2026-000001');

INSERT INTO etape_don (don_id, etape, date_heure, donnees)
SELECT don.id, step.etape, step.date_heure, step.donnees
FROM don
JOIN (VALUES
    ('ACCUEIL',           TIMESTAMP '2026-11-01 09:00:00', '{"questionnaire":"demo"}'),
    ('ENTRETIEN_MEDICAL', TIMESTAMP '2026-11-01 09:15:00', '{"tension":"120/80","decision":"APTE"}'),
    ('PRELEVEMENT',       TIMESTAMP '2026-11-01 09:30:00', '{"volume":450}'),
    ('REPOS',             TIMESTAMP '2026-11-01 09:45:00', '{"dureeMinutes":15}')
) AS step(etape, date_heure, donnees) ON TRUE
WHERE don.numero_certificat = 'CERT-2026-000001'
  AND NOT EXISTS (SELECT 1 FROM etape_don WHERE don_id = don.id);

UPDATE donneur SET premier_don = FALSE WHERE cin = '00000001';