import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../config/app_config.dart';
import '../constants/app_role.dart';
import '../network/api_client.dart';
import 'auth_api.dart';

/// A client without a token: the login call itself must not depend on the
/// session it is about to create.
///
/// Mock mode signs in offline with the four demo usernames; live mode calls
/// `POST /api/v1/auth/login` on the Gateway.
final authApiProvider = Provider<AuthApi>(
  (ref) => AppConfig.useMocks ? MockAuthApi() : HttpAuthApi(ApiClient()),
);

/// In-memory session. The token lasts one hour and is never persisted, as the
/// guide asks (S1-09).
class AuthState {
  const AuthState({
    this.token,
    this.username,
    this.role = AppRole.donor,
    this.signingIn = false,
  });

  final String? token;
  final String? username;
  final AppRole role;
  final bool signingIn;

  bool get isSignedIn => token != null;
}

class AuthController extends Notifier<AuthState> {
  @override
  AuthState build() => const AuthState();

  Future<void> signIn({
    required String username,
    required String password,
  }) async {
    if (state.signingIn) return;

    state = AuthState(username: username, role: state.role, signingIn: true);
    try {
      final data = await ref
          .read(authApiProvider)
          .login(username: username, password: password);
      state = AuthState(
        token: data.token,
        username: data.username,
        role: data.role,
      );
    } catch (_) {
      state = AuthState(username: username);
      rethrow;
    }
  }

  void signOut() => state = const AuthState();
}

final authProvider = NotifierProvider<AuthController, AuthState>(
  AuthController.new,
);
