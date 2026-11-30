import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/config/app_config.dart';
import '../../../../core/network/network_providers.dart';
import '../../../../core/providers/core_providers.dart';
import '../../../../core/session/donor_session.dart';
import '../../../../data/mock/mock_donor_repository.dart';
import '../../../../data/models/eligibility.dart';
import '../../../../data/remote/donneurs_api.dart';
import '../../../../data/remote/live_donor_repository.dart';
import '../../../../data/repositories/donor_repository.dart';

/// The donor data source: the local rules by default, the Gateway for the
/// features listed in [AppConfig.liveFeatures] (S1-02/S1-10).
///
/// Only donor registration is ready on the Gateway today, so the live
/// repository still reads eligibility from the local rule engine.
final donorRepositoryProvider = Provider<DonorRepository>((ref) {
  final mock = MockDonorRepository(clock: ref.watch(clockProvider));
  if (!AppConfig.isLive('donors')) return mock;
  return LiveDonorRepository(
    DonneursApi(ref.watch(apiClientProvider)),
    ref.watch(donorSessionProvider),
    eligibilitySource: mock,
    onRegistered: mock.remember,
  );
});

/// Eligibility of the donor in session.
///
/// The `variant` argument is a demo control driven by the `?state=` query
/// parameter, so each outcome can be reviewed at `/donor/eligibility?state=...`.
/// The real service always answers for the donor in session and ignores it.
final eligibilityProvider = FutureProvider.family<Eligibility, String?>(
  (ref, variant) =>
      ref.watch(donorRepositoryProvider).eligibility(variant: variant),
  retry: noRetry,
);