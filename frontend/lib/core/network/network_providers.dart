import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'api_client.dart';

/// One shared client for the whole app, so the token and the timeouts are set
/// in one place (step S1-02).
final apiClientProvider = Provider<ApiClient>((ref) => ApiClient());