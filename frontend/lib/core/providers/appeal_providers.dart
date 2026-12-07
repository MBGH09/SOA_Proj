import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/mock/mock_appeal_repository.dart';
import '../../data/models/appeal.dart';
import '../../data/remote/demandes_api.dart';
import '../../data/remote/live_appeal_repository.dart';
import '../../data/repositories/appeal_repository.dart';
import '../config/app_config.dart';
import '../network/network_providers.dart';
import 'core_providers.dart';

/// The appeals backend: the in-memory fixtures in demo mode, the Gateway when
/// the `appeals` feature is live (S6-07).
///
/// The service serves `/appels` in full; there is no partial deployment to
/// paper over, so a failure reaches the screen as an error.
final appealRepositoryProvider = Provider<AppealRepository>((ref) {
  if (!AppConfig.isLive('appeals')) return MockAppealRepository();
  return LiveAppealRepository(DemandesApi(ref.watch(apiClientProvider)));
});

/// The appeals a donor can answer (01 Open blood appeals).
final openAppealsProvider = FutureProvider<List<Appeal>>(
  (ref) => ref.watch(appealRepositoryProvider).fetchOpenAppeals(),
  retry: noRetry,
);

/// Every appeal, for the hospital screen that opens and closes them.
final allAppealsProvider = FutureProvider<List<Appeal>>(
  (ref) => ref.watch(appealRepositoryProvider).fetchAppeals(),
  retry: noRetry,
);
