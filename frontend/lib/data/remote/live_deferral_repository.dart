import '../../core/errors/api_error.dart';
import '../../core/time/clock.dart';
import '../models/blood_group.dart';
import '../models/deferral.dart';
import '../repositories/deferral_repository.dart';
import 'donneurs_api.dart';

/// Live deferrals through the Gateway.
///
/// The contract has no reason-list endpoint, so the reference list stays the
/// agreed enum. The CIN lookup is real: staff may filter the donor directory
/// by exact CIN, then read the donor's deferrals.
class LiveDeferralRepository implements DeferralRepository {
  LiveDeferralRepository(this._api, {this.clock = const SystemClock()});

  final DonneursApi _api;
  final Clock clock;

  static const _reasons = <DeferralReason>[
    DeferralReason(
      code: 'TATOUAGE',
      label: 'Tattoo',
      weeks: 4,
      durationLabel: '4 weeks',
    ),
    DeferralReason(
      code: 'PIERCING',
      label: 'Piercing',
      weeks: 4,
      durationLabel: '4 weeks',
    ),
    DeferralReason(
      code: 'CHIRURGIE',
      label: 'Surgery',
      weeks: 13,
      durationLabel: '3 months',
    ),
    DeferralReason(
      code: 'ANTIBIOTIQUES',
      label: 'Antibiotics',
      weeks: 2,
      durationLabel: '2 weeks',
    ),
    DeferralReason(
      code: 'INFECTION',
      label: 'Infection',
      weeks: 2,
      durationLabel: '2 weeks',
    ),
  ];

  @override
  Future<List<DeferralReason>> reasons() async =>
      List<DeferralReason>.unmodifiable(_reasons);

  @override
  Future<DeferralLookup?> lookup(
    String cin, {
    String? variant,
  }) async {
    final donor = await _donorByCin(cin);
    if (donor == null) return null;
    final donorId = '${donor['id']}';
    final deferrals = await _api.deferrals(donorId);
    final active = deferrals
        .map((json) => _deferral(json, donor))
        .where((deferral) => deferral.isActiveAt(clock.now()))
        .toList(growable: false);
    return DeferralLookup(
      donor: DonorSummary(
        cin: '${donor['cin']}',
        name: '${donor['prenom'] ?? ''} ${donor['nom'] ?? ''}'.trim(),
        bloodGroup:
            BloodGroup.fromApi('${donor['groupeSanguin']}') ?? BloodGroup.oPos,
      ),
      current: active.isEmpty ? null : active.first,
    );
  }

  @override
  Future<Deferral> record(DeferralDraft draft, {String? variant}) async {
    if (draft.endDate.isBefore(draft.startDate)) {
      throw const ApiError(
        status: 400,
        message: 'INVALID_RANGE',
        fieldErrors: {
          'endDate': 'The end date cannot be before the start date.',
        },
      );
    }
    final donor = await _donorByCin(draft.cin);
    if (donor == null) {
      throw ApiError(
        status: 404,
        message: 'DONOR_NOT_FOUND',
        fieldErrors: {'cin': 'No donor matches ${draft.cin}.'},
      );
    }
    final json = await _api.addDeferral('${donor['id']}', draft.toJson());
    return _deferral(json, donor);
  }

  Future<Map<String, dynamic>?> _donorByCin(String cin) async {
    final rows = await _api.donors(cin: cin.trim());
    return rows.isEmpty ? null : rows.first;
  }

  Deferral _deferral(
    Map<String, dynamic> json,
    Map<String, dynamic> donor,
  ) {
    final code = '${json['motif']}';
    final reason = _reasons.firstWhere(
      (item) => item.code == code,
      orElse: () => _reasons.first,
    );
    return Deferral(
      id: '${json['id']}',
      reason: reason,
      startDate: DateTime.parse('${json['dateDebut']}'),
      endDate: DateTime.parse('${json['dateFin']}'),
      donorName: '${donor['prenom'] ?? ''} ${donor['nom'] ?? ''}'.trim(),
      bloodGroup: BloodGroup.fromApi('${donor['groupeSanguin']}'),
    );
  }
}
