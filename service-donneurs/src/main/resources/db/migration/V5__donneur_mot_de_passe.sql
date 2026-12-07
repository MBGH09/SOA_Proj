-- A registered donor signs in with the 8-digit CIN as username and a password
-- chosen at registration. Only the BCrypt hash is stored; the clear password
-- never reaches the database. The column is nullable so that the donors seeded
-- before this change stay readable: they simply cannot sign in by CIN yet and
-- must register (or a staff member must set a password).
ALTER TABLE donneur
    ADD COLUMN mot_de_passe_hash VARCHAR(100);
