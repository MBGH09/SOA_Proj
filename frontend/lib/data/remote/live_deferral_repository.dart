import '../../core/errors/api_error.dart';
import '../models/deferral.dart';
import '../repositories/deferral_repository.dart';

/// Live deferral mutations. The contract has no reason-list endpoint or CIN
/// lookup; reasons are the contract enum, while lookup/record stop explicitly
/// where donor identity cannot be resolved safely.
class LiveDeferralRepository implements DeferralRepository {
  LiveDeferralRepository();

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
  }) async => throw ApiError(
    status: 501,
    message: 'CONTRACT_GAP',
    fieldErrors: {
      'cin':
          'The contract cannot search donors by CIN or list their active deferral.',
    },
  );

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
    // The endpoint requires donorId, but this form only has a CIN and the
    // contract has no CIN lookup. Do not post against a guessed donor.
    throw const ApiError(
      status: 501,
      message: 'CONTRACT_GAP',
      fieldErrors: {
        'cin':
            'A deferral cannot be posted until the donor id is resolved from CIN.',
      },
    );
  }
}
