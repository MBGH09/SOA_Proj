ALTER TABLE etape_don
    ALTER COLUMN donnees TYPE TEXT
    USING donnees::TEXT;
