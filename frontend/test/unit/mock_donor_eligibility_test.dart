import 'package:blood_network/core/time/clock.dart';
import 'package:blood_network/data/mock/mock_donor_repository.dart';
import 'package:blood_network/data/models/blood_group.dart';
import 'package:blood_network/data/models/donor.dart';
import 'package:blood_network/data/models/eligibility.dart';
import 'package:flutter_test/flutter_test.dart';

DonorDraft _draft({
  required DateTime dateOfBirth,
  required bool premierDon,
  int weightKg = 62,
}) => DonorDraft(
  fullName: 'Amira Ben Salah',
  cin: '09123456',
  dateOfBirth: dateOfBirth,
  weightKg: weightKg,
  bloodGroup: BloodGroup.oPos,
  city: 'Sfax',
  phone: '+21692445210',
  premierDon: premierDon,
  password: 'motdepasse',
);

void main() {
  final now = DateTime(2026, 11, 27);

  Future<Eligibility> eligibilityFor(DonorDraft draft) async {
    final repository = MockDonorRepository(clock: FrozenClock(now));
    await repository.register(draft);
    return repository.eligibility();
  }

  test('a first-time donor over 65 is NON_ELIGIBLE (R2)', () async {
    final result = await eligibilityFor(
      _draft(dateOfBirth: DateTime(1959, 1, 1), premierDon: true), // 67
    );

    expect(result.decision, EligibilityDecision.notEligible);
    expect(
      result.checks.any(
        (check) => !check.satisfied && check.label.contains('65'),
      ),
      isTrue,
    );
  });

  test('a returning donor over 65 is still ELIGIBLE (R1)', () async {
    final result = await eligibilityFor(
      _draft(dateOfBirth: DateTime(1959, 1, 1), premierDon: false), // 67
    );

    expect(result.decision, EligibilityDecision.eligible);
  });

  test('a first-time donor under 65 is ELIGIBLE', () async {
    final result = await eligibilityFor(
      _draft(dateOfBirth: DateTime(1990, 1, 1), premierDon: true), // 36
    );

    expect(result.decision, EligibilityDecision.eligible);
  });

  test('a first-time donor of exactly 66 is NOT_ELIGIBLE (R2 boundary)',
      () async {
    final result = await eligibilityFor(
      _draft(dateOfBirth: DateTime(1960, 11, 27), premierDon: true), // 66
    );

    expect(result.decision, EligibilityDecision.notEligible);
  });

  test('a first-time donor of exactly 65 is ELIGIBLE (R2 boundary)', () async {
    final result = await eligibilityFor(
      _draft(dateOfBirth: DateTime(1961, 11, 27), premierDon: true), // 65
    );

    expect(result.decision, EligibilityDecision.eligible);
  });

  test('weight below 50 kg is NON_ELIGIBLE (R3)', () async {
    final result = await eligibilityFor(
      _draft(
        dateOfBirth: DateTime(1990, 1, 1),
        premierDon: true,
        weightKg: 48,
      ),
    );

    expect(result.decision, EligibilityDecision.notEligible);
  });
}