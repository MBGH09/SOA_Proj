import 'dart:convert';

import 'package:flutter/services.dart' show rootBundle;

import '../../core/config/app_config.dart';
import '../../core/errors/api_error.dart';
import '../../core/time/clock.dart';
import '../models/donor.dart';
import '../models/eligibility.dart';
import '../repositories/donor_repository.dart';

/// In-memory Donneurs service.
///
/// CIN `12345678` always conflicts, so the 409 state can be reviewed by hand.
/// Once a donor is registered, eligibility is computed from their own answers
/// so the first-donation rule (R2) is applied for real instead of coming from a
/// fixed fixture.
class MockDonorRepository implements DonorRepository {
  MockDonorRepository({this.clock = const SystemClock()});

  static const String conflictingCin = '12345678';

  /// National rule defaults (study §16). The real service reads them from its
  /// environment; the mock keeps the same defaults so the demo matches.
  static const int ageMin = 18;
  static const int ageMax = AppConfig.ageMax;
  static const int agePremierDonMax = 65;
  static const int weightMinKg = 50;

  final Clock clock;
  Donor? _donor;

  /// The donor registered in this demo session, if any. Later screens
  /// (appointments, certificates) read the identity from here.
  Donor? get donor => _donor;

  /// Keeps the identity of a donor registered through the Gateway.
  ///
  /// The live eligibility endpoint is not exposed yet, so the local rule
  /// engine still answers; it needs the name, age and weight of the real donor
  /// rather than the fixture. No conflict check is applied here: the Gateway
  /// already refused a duplicate CIN.
  void remember(Donor donor) => _donor = donor;

  @override
  Future<Donor> register(DonorDraft draft) async {
    await _latency();

    if (draft.cin == conflictingCin) {
      throw const ApiError(
        status: 409,
        message: 'CIN_ALREADY_EXISTS',
        fieldErrors: {'cin': 'An account already exists with this ID number.'},
      );
    }

    final donor = Donor(
      id: 'D-2026-001',
      fullName: draft.fullName,
      cin: draft.cin,
      dateOfBirth: draft.dateOfBirth,
      weightKg: draft.weightKg,
      bloodGroup: draft.bloodGroup,
      city: draft.city,
      phone: draft.phone,
      premierDon: draft.premierDon,
    );
    _donor = donor;
    return donor;
  }

  @override
  Future<Eligibility> eligibility({String? variant}) async {
    await _latency();

    // `?state=` keeps the prepared demo outcomes reachable.
    if (variant != null) {
      final raw = await rootBundle.loadString(
        'lib/data/mock/fixtures/eligibility_$variant.json',
      );
      return Eligibility.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    }

    final donor = _donor;
    if (donor == null) {
      // No donor in session: keep the designed "deferred" example.
      final raw = await rootBundle.loadString(
        'lib/data/mock/fixtures/eligibility.json',
      );
      return Eligibility.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    }

    return _eligibilityFor(donor, clock.now());
  }

  Eligibility _eligibilityFor(Donor donor, DateTime now) {
    final age = donor.ageAt(now);
    final ageInRange = age >= ageMin && age <= ageMax;
    final firstDonationTooOld =
        donor.premierDon && age > agePremierDonMax;
    final weightOk = donor.weightKg >= weightMinKg;

    final checks = <EligibilityCheck>[
      EligibilityCheck(
        label: 'Between $ageMin and $ageMax years old',
        detail: 'You are $age · ${ageInRange ? 'satisfied' : 'not satisfied'}',
        satisfied: ageInRange,
      ),
      EligibilityCheck(
        label: 'First donation at or before 65',
        detail: firstDonationTooOld
            ? 'A first donation after 65 is not accepted'
            : 'satisfied',
        satisfied: !firstDonationTooOld,
      ),
      EligibilityCheck(
        label: 'Weight at least $weightMinKg kg',
        detail:
            'You recorded ${donor.weightKg} kg · '
            '${weightOk ? 'satisfied' : 'not satisfied'}',
        satisfied: weightOk,
      ),
      const EligibilityCheck(
        label: 'No fever or infection for 14 days',
        detail: 'Declared on your questionnaire',
        satisfied: true,
      ),
    ];

    if (firstDonationTooOld) {
      return Eligibility(
        decision: EligibilityDecision.notEligible,
        headline: 'You cannot donate for now',
        summary:
            'A first donation is accepted up to 65 years old. A physician at '
            'the centre can review your case.',
        checks: checks,
      );
    }

    if (!weightOk) {
      return Eligibility(
        decision: EligibilityDecision.notEligible,
        headline: 'You cannot donate for now',
        summary:
            'Your weight is below the $weightMinKg kg minimum. A physician at '
            'the centre can review your case.',
        checks: checks,
      );
    }

    if (!ageInRange) {
      return Eligibility(
        decision: EligibilityDecision.notEligible,
        headline: 'You cannot donate for now',
        summary:
            'Donations are accepted between $ageMin and $ageMax years old.',
        checks: checks,
      );
    }

    return Eligibility(
      decision: EligibilityDecision.eligible,
      headline: 'You can donate',
      summary:
          'You meet the national rules today. Choose a centre and book a slot '
          'when it suits you.',
      checks: checks,
    );
  }

  Future<void> _latency() async {
    await Future<void>.delayed(const Duration(milliseconds: 300));
  }
}