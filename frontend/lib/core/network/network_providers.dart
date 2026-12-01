import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../auth/auth_providers.dart';
import 'api_client.dart';

/// One shared client for the whole app, so the token and the timeouts are set
/// in one place (step S1-02).
///
/// The token comes from the login page: when it changes, every repository that
/// watches this provider is rebuilt with the new bearer header.
final apiClientProvider = Provider<ApiClient>((ref) {
  final token = ref.watch(authProvider.select((state) => state.token));
  return ApiClient(
    token: token,
    onUnauthorized: token == null
        ? null
        : () => ref.read(authProvider.notifier).signOut(),
  );
});
