import 'package:blood_network/core/errors/api_error.dart';
import 'package:blood_network/core/session/donor_session.dart';
import 'package:blood_network/data/models/blood_group.dart';
import 'package:blood_network/data/models/donor.dart';
import 'package:blood_network/data/models/eligibility.dart';
import 'package:blood_network/data/remote/live_donor_repository.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fake_donneurs_api.dart';

/// S1-02/S1-10: the donor repository can talk to the Gateway, not only the
/// mock, and it applies R2 from the contract answer.
void main() {
  DonorDraft draft({bool premierDon = true}) => DonorDraft(
    fullName: 'Amira Ben Salah',
    cin: '09123456',
    dateOfBirth: DateTime(1960, 1, 1),
    weightKg: 62,
    bloodGroup: BloodGroup.oPos,
    city: 'Sfax',
    phone: '+21692445210',
    premierDon: premierDon,
    password: 'motdepasse',
  );

  test('register maps the contract donor and remembers its id', () async {
    final api = FakeDonneursApi()
      ..onRegister = (body) {
        expect(body['premierDon'], isTrue);
        expect(body['groupeSanguin'], 'O_POS');
        expect(body['nom'], 'Ben Salah');
        expect(body['prenom'], 'Amira');
        expect(body['motDePasse'], 'motdepasse');
        return {
          'id': 7,
          'nom': 'Ben Salah',
          'prenom': 'Amira',
          'cin': '09123456',
          'dateNaissance': '1960-01-01',
          'poidsKg': 62,
          'groupeSanguin': 'O_POS',
          'ville': 'Sfax',
          'telephone': '+21692445210',
          'premierDon': true,
        };
      };
    final session = DonorSession();
    final repository = LiveDonorRepository(api, session);

    final donor = await repository.register(draft());

    expect(donor.id, '7');
    expect(donor.fullName, 'Amira Ben Salah');
    expect(donor.premierDon, isTrue);
    expect(session.donorId, '7');
  });

  test('a first donation after 65 is NON_ELIGIBLE (R2)', () async {
    final api = FakeDonneursApi()
      ..onEligibility = (donorId) {
        expect(donorId, '7');
        return {
          'statut': 'NON_ELIGIBLE',
          'raisons': ['PREMIER_DON_APRES_65'],
        };
      };
    final session = DonorSession()..donorId = '7';
    final repository = LiveDonorRepository(api, session);

    final result = await repository.eligibility();

    expect(result.decision, EligibilityDecision.notEligible);
    expect(result.checks.single.label, contains('65'));
  });

  test('eligibility without a donor in session is a readable 404', () async {
    final repository = LiveDonorRepository(FakeDonneursApi(), DonorSession());

    await expectLater(
      repository.eligibility(),
      throwsA(
        isA<ApiError>().having((error) => error.status, 'status', 404),
      ),
    );
  });
}