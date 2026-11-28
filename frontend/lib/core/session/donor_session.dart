import 'package:flutter_riverpod/flutter_riverpod.dart';

/// The donor created by the registration call, kept for the rest of the
/// session.
///
/// The mock repositories own their donor; a live client has to carry the id the
/// Gateway assigned (`POST /api/v1/donneurs`), because eligibility, booking and
/// certificates are all addressed by `donneurId`.
class DonorSession {
  String? donorId;

  bool get hasDonor => donorId != null;
}

final donorSessionProvider = Provider<DonorSession>((ref) => DonorSession());