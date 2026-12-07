# Tests manuels — service-cnts (SOAP)

> URL de base : `http://localhost:8084/ws`  
> WSDL auto-généré : `http://localhost:8084/ws/cnts.wsdl`

## 1. enregistrerPrelevement

```bash
curl -s -X POST http://localhost:8084/ws \
  -H "Content-Type: text/xml;charset=UTF-8" \
  -H "SOAPAction: \"\"" \
  -d '
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                  xmlns:tns="http://iit.tn/soa/cnts">
  <soapenv:Body>
    <tns:enregistrerPrelevementRequest>
      <tns:donIdLocal>DON-MANUAL-001</tns:donIdLocal>
      <tns:groupeSanguin>O_POS</tns:groupeSanguin>
      <tns:volumeMl>450</tns:volumeMl>
      <tns:centreId>CRTS-SFAX</tns:centreId>
      <tns:datePrelevement>2026-11-01</tns:datePrelevement>
    </tns:enregistrerPrelevementRequest>
  </soapenv:Body>
</soapenv:Envelope>' | xmllint --format -
```

**Réponse attendue :** `numeroDonNational` = `DN-2026-XXXXXX`, `statut` = `QUALIFICATION_EN_COURS`

---

## 2. demanderApprovisionnement

```bash
curl -s -X POST http://localhost:8084/ws \
  -H "Content-Type: text/xml;charset=UTF-8" \
  -H "SOAPAction: \"\"" \
  -d '
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                  xmlns:tns="http://iit.tn/soa/cnts">
  <soapenv:Body>
    <tns:demanderApprovisionnementRequest>
      <tns:hopitalId>CHU-SFAX-01</tns:hopitalId>
      <tns:region>SFAX</tns:region>
      <tns:groupeSanguin>A_POS</tns:groupeSanguin>
      <tns:composant>CGR</tns:composant>
      <tns:quantite>2</tns:quantite>
      <tns:urgence>NORMALE</tns:urgence>
      <tns:demandeId>DEM-MANUAL-001</tns:demandeId>
    </tns:demanderApprovisionnementRequest>
  </soapenv:Body>
</soapenv:Envelope>' | xmllint --format -
```

**Réponse attendue :** `reference` = `APP-2026-XXXXXX`, `centreSource` = `CRTS-SFAX` ou `CNTS-TUNIS`, `statut` = `ACCORDEE`

---

## 3. delivrerCertificatDon

> Prérequis : appeler `enregistrerPrelevement` d'abord et noter `numeroDonNational`.

```bash
curl -s -X POST http://localhost:8084/ws \
  -H "Content-Type: text/xml;charset=UTF-8" \
  -H "SOAPAction: \"\"" \
  -d '
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                  xmlns:tns="http://iit.tn/soa/cnts">
  <soapenv:Body>
    <tns:delivrerCertificatDonRequest>
      <tns:donIdLocal>DON-MANUAL-001</tns:donIdLocal>
      <tns:numeroDonNational>DN-2026-000001</tns:numeroDonNational>
      <tns:donneurRef>REF-ANON-001</tns:donneurRef>
      <tns:centreId>CRTS-SFAX</tns:centreId>
      <tns:dateDon>2026-11-01</tns:dateDon>
    </tns:delivrerCertificatDonRequest>
  </soapenv:Body>
</soapenv:Envelope>' | xmllint --format -
```

**Réponse attendue :** `numeroCertificat` = `CERT-2026-XXXXXX`, `statut` = `VALIDE`

---

## 4. Test de simulation (CNTS_FAIL_RATE)

Démarrer avec `CNTS_FAIL_RATE=1.0` pour vérifier la panne simulée :

```bash
CNTS_FAIL_RATE=1.0 java -jar target/service-cnts-*.jar
```

Tout appel SOAP doit retourner un `SOAP-ENV:Server` fault avec le message `Service CNTS temporairement indisponible (simulation)`.
