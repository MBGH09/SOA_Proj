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
    final decision = EligibilityDecision.fromApi(json['statut'] as String);
    final reasons = (json['raisons'] as List<dynamic>? ?? const [])
        .map((reason) => '$reason')
        .toList(growable: false);
    final eligibleFrom = json['dateFin'] == null
        ? null
        : DateTime.parse(json['dateFin'] as String);

    final checks = reasons
        .map(
          (reason) => EligibilityCheck(
            label: _reasonLabel(reason),
            detail: _reasonDetail(reason),
            satisfied: false,
          ),
        )
        .toList(growable: false);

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
