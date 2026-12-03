import '../../core/errors/api_error.dart';
import '../../core/session/donor_session.dart';
import '../models/donor.dart';
import '../models/eligibility.dart';
import '../repositories/donor_repository.dart';
import 'donneurs_api.dart';

/// Donor registration and eligibility through the Gateway.
///
/// The mock keeps the donor in memory; the live client remembers the id the
/// Gateway assigned so the next calls can address the donor.
class LiveDonorRepository implements DonorRepository {
  LiveDonorRepository(
    this._api,
    this._session, {
    this.eligibilitySource,
    this.onRegistered,
  });

  final DonneursApi _api;
  final DonorSession _session;

  /// Local rule engine used while `GET /api/eligibility/{cin}` is not routed
  /// by the Gateway. Registration is real; only the eligibility answer stays
  /// local. Remove this fallback once the route exists.
  final DonorRepository? eligibilitySource;

  /// Lets the mock session learn the donor the Gateway created, so the local
  /// eligibility engine and the mock screens see the same identity.
  final void Function(Donor donor)? onRegistered;

  @override
  Future<Donor> register(DonorDraft draft) async {
    final json = await _api.register(draft.toJson());
    final donor = Donor.fromContract(json);
    _session.donorId = donor.id;
    onRegistered?.call(donor);
    return donor;
  }

  @override
  Future<Eligibility> eligibility({String? variant}) async {
    final local = eligibilitySource;
    if (local != null) return local.eligibility(variant: variant);

    final donorId = _session.donorId;
    if (donorId == null) {
      throw const ApiError(
        status: 404,
        message: 'NO_DONOR_IN_SESSION',
        fieldErrors: {'donor': 'Register a donor before checking eligibility.'},
      );
    }
    final json = await _api.eligibility(donorId);
    return _eligibilityFromContract(json);
  }

  Eligibility _eligibilityFromContract(Map<String, dynamic> json) {
    final decision = EligibilityDecision.fromApi(
      (json['statut'] ?? (json['eligible'] == true ? 'ELIGIBLE' : '')) as String,
    );
    // v1.1 sends one `motif` plus the per-rule `controles`; the historical
    // payload sent a `raisons` list. Accept both.
    final reasons = <String>[
      if (json['motif'] != null) '${json['motif']}',
      ...(json['raisons'] as List<dynamic>? ?? const []).map((r) => '$r'),
    ];
    final end = json['dateFinAjournement'] ?? json['dateFin'];
    final eligibleFrom = end == null ? null : DateTime.tryParse('$end');

    final controls = json['controles'] as List<dynamic>?;
    final checks = controls == null || controls.isEmpty
        ? reasons
              .map(
                (reason) => EligibilityCheck(
                  label: _reasonLabel(reason),
                  detail: _reasonDetail(reason),
                  satisfied: false,
                ),
              )
              .toList(growable: false)
        : controls.map((item) {
            final control = item as Map<String, dynamic>;
            final rule = '${control['regle']}';
            final satisfied = control['satisfait'] as bool? ?? false;
            final value = control['valeur'] as String?;
            final threshold = control['seuil'] as String?;
            return EligibilityCheck(
              label: _ruleLabel(rule),
              detail: _ruleDetail(rule, value: value, threshold: threshold),
              satisfied: satisfied,
            );
          }).toList(growable: false);

    return Eligibility(
      decision: decision,
      headline: switch (decision) {
        EligibilityDecision.eligible => 'You can donate',
        EligibilityDecision.deferred => 'Take a break for now',
        EligibilityDecision.notEligible => 'You cannot donate for now',
      },
      summary: switch (decision) {
        EligibilityDecision.eligible =>
          'You meet the national rules today. Choose a centre and book a slot '
              'when it suits you.',
        EligibilityDecision.deferred =>
          eligibleFrom == null
              ? 'A temporary deferral is active. A physician at the centre can '
                    'review your case.'
              : 'A temporary deferral is active until '
                    '${eligibleFrom.day}/${eligibleFrom.month}/'
                    '${eligibleFrom.year}.',
        EligibilityDecision.notEligible =>
          reasons.contains('PREMIER_DON_APRES_65')
              ? 'A first donation is accepted up to 65 years old. A physician '
                    'at the centre can review your case.'
              : 'One of the national rules is not met today. A physician at '
                    'the centre can review your case.',
      },
      checks: checks,
      eligibleFrom: eligibleFrom,
    );
  }

  String _ruleLabel(String rule) => switch (rule) {
    'R1_AGE' => 'Age between 18 and 70',
    'R2_PREMIER_DON_APRES_65' => 'First donation at or before 65',
    'R3_POIDS' => 'Weight at least 50 kg',
    'R4_AJOURNEMENT' => 'No active deferral',
    _ => rule.replaceAll('_', ' ').toLowerCase(),
  };

  String _ruleDetail(
    String rule, {
    String? value,
    String? threshold,
  }) {
    final observed = value == null ? '' : ' (observed: $value)';
    final limit = threshold == null ? '' : ' (limit: $threshold)';
    return switch (rule) {
          'R1_AGE' => 'A donation is accepted between 18 and 70$limit$observed',
          'R2_PREMIER_DON_APRES_65' =>
            'A first donation after 65 is not accepted$observed',
          'R3_POIDS' => 'The donor must weigh at least 50 kg$limit$observed',
          'R4_AJOURNEMENT' => 'A running deferral blocks donation$observed',
          _ => 'See the centre for the exact reason',
        };
  }

  String _reasonLabel(String reason) => switch (reason) {
    'PREMIER_DON_APRES_65' => 'First donation at or before 65',
    'POIDS_INSUFFISANT' || 'POIDS_SOUS_MINIMUM' => 'Weight at least 50 kg',
    'AJOURNEMENT_ACTIF' => 'Active deferral',
    _ => reason.replaceAll('_', ' ').toLowerCase(),
  };

  String _reasonDetail(String reason) => switch (reason) {
    'PREMIER_DON_APRES_65' => 'A first donation after 65 is not accepted',
    'POIDS_INSUFFISANT' ||
    'POIDS_SOUS_MINIMUM' => 'The donor is below the 50 kg minimum',
    'AJOURNEMENT_ACTIF' => 'The deferral is still running',
    _ => 'See the centre for the exact reason',
  };
}
