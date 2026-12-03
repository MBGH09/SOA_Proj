import 'package:blood_network/core/errors/api_error.dart';
import 'package:blood_network/core/time/clock.dart';
import 'package:blood_network/data/models/deferral.dart';
import 'package:blood_network/data/remote/live_certificate_repository.dart';
import 'package:blood_network/data/remote/live_deferral_repository.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fake_donneurs_api.dart';

/// S1-03/S3-08: the donor certificate list and the deferral lookup read the
/// Gateway contract instead of the fixtures.
void main() {
  Map<String, dynamic> donJson({int id = 1, String etape = 'TERMINE'}) => {
    'id': id,
    'etape': etape,
    'dateDebut': '2026-11-12T09:00:00',
  };

  Map<String, dynamic> certificateJson({int donId = 1}) => {
    'donId': donId,
    'statut': 'EMIS',
    'numeroCertificat': 'CERT-2026-000314',
    'numeroDonNational': 'TN-2026-000314',
    'dateDon': '2026-11-12',
    'dateEmission': '2026-11-12',
    'nomDonneur': 'Amira Ben Salah',
    'cinMasque': '08******',
    'centre': 'CRTS Sfax',
    'volumeMl': 450,
    'autoriteEmettrice': 'CNTS',
  };

  Map<String, dynamic> donorJson() => {
    'id': 7,
    'cin': '09123456',
    'nom': 'Ben Salah',
    'prenom': 'Amira',
    'groupeSanguin': 'O_NEG',
  };

  test('the certificate list reads one certificate per finished visit', () async {
    final api = FakeDonneursApi();
    api.donsResponse = [donJson(id: 1), donJson(id: 2, etape: 'REFUSE')];
    api.onCertificate = (donationId) =>
        certificateJson(donId: int.parse(donationId));

    final certificates = await LiveCertificateRepository(api).mine();

    expect(certificates, hasLength(1));
    final certificate = certificates.single;
    expect(certificate.number, 'CERT-2026-000314');
    expect(certificate.donationId, '1');
    expect(certificate.donorName, 'Amira Ben Salah');
    expect(certificate.donationDate, DateTime(2026, 11, 12));
    expect(certificate.authority, 'CNTS');
    expect(certificate.volumeMl, 450);
  });

  test('a visit without a certificate is skipped, not an error', () async {
    final api = FakeDonneursApi();
    api.donsResponse = [donJson(id: 1)];
    api.onCertificate = (donationId) => throw const ApiError(
      status: 404,
      message: 'CERTIFICAT_INTROUVABLE',
    );

    final certificates = await LiveCertificateRepository(api).mine();

    expect(certificates, isEmpty);
  });

  test('an active deferral is read from the donor directory', () async {
    final api = FakeDonneursApi();
    api.onDonors = ({groupe, ville, cin, page, size}) => [donorJson()];
    api.deferralsResponse = [
      {
        'id': 3,
        'donneurId': 7,
        'motif': 'TATOUAGE',
        'dateDebut': '2026-11-01',
        'dateFin': '2026-12-31',
      },
    ];

    final lookup = await LiveDeferralRepository(
      api,
      clock: FrozenClock(DateTime(2026, 11, 27, 10)),
    ).lookup('09123456');

    expect(lookup, isNotNull);
    expect(lookup!.donor.name, 'Amira Ben Salah');
    expect(lookup.current!.reason.code, 'TATOUAGE');
  });

  test('an unknown CIN has no deferral lookup', () async {
    final api = FakeDonneursApi();
    api.onDonors = ({groupe, ville, cin, page, size}) => [];

    final lookup = await LiveDeferralRepository(api).lookup('00000000');

    expect(lookup, isNull);
  });

  test('recording a deferral sends the contract body for the donor id', () async {
    final api = FakeDonneursApi();
    api.onDonors = ({groupe, ville, cin, page, size}) => [donorJson()];
    api.onAddDeferral = (donorId, body) {
      expect(donorId, '7');
      expect(body, {
        'motif': 'TATOUAGE',
        'dateDebut': '2026-11-27',
        'dateFin': '2026-12-25',
      });
      return {
        'id': 4,
        'donneurId': 7,
        'motif': 'TATOUAGE',
        'dateDebut': '2026-11-27',
        'dateFin': '2026-12-25',
      };
    };

    final deferral = await LiveDeferralRepository(api).record(
      DeferralDraft(
        cin: '09123456',
        reasonCode: 'TATOUAGE',
        startDate: DateTime(2026, 11, 27),
        endDate: DateTime(2026, 12, 25),
      ),
    );

    expect(deferral.id, '4');
    expect(deferral.reason.code, 'TATOUAGE');
  });
}
