import 'dart:convert';

import '../constants/app_role.dart';
import '../errors/api_error.dart';
import '../network/api_client.dart';

/// One successful sign-in: the JWT and what it says about the user.
class AuthSessionData {
  const AuthSessionData({
    required this.token,
    required this.username,
    required this.role,
  });

  final String token;
  final String username;
  final AppRole role;
}

/// The Gateway login (`POST /api/v1/auth/login`, S2-07).
///
/// Kept behind an interface so a widget test can sign in without a network.
abstract interface class AuthApi {
  Future<AuthSessionData> login({
    required String username,
    required String password,
  });
}

class HttpAuthApi implements AuthApi {
  HttpAuthApi(this._client);

  final ApiClient _client;

  @override
  Future<AuthSessionData> login({
    required String username,
    required String password,
  }) async {
    final payload = await _client.post(
      '/api/v1/auth/login',
      body: {'username': username, 'password': password},
    );

    final token = payload is Map ? payload['token'] : null;
    if (token is! String || token.isEmpty) {
      throw const ApiError(
        status: 503,
        message: 'LOGIN_RESPONSE_WITHOUT_TOKEN',
      );
    }

    return AuthSessionData(
      token: token,
      username: username,
      // The Gateway puts the official role in the JWT `role` claim. The
      // username fallback only covers a malformed/opaque token.
      role: roleFromToken(token) ?? roleFromUsername(username),
    );
  }
}

/// Offline sign-in for mock mode (`USE_MOCKS=true`).
///
/// The demo has no server, so the four demo usernames are accepted with any
/// non-empty password and the area comes from the username. Nothing is signed
/// and no credential is stored: the session only feeds the role-based shell.
class MockAuthApi implements AuthApi {
  static const Set<String> usernames = {'donor', 'staff', 'hopital', 'admin'};

  @override
  Future<AuthSessionData> login({
    required String username,
    required String password,
  }) async {
    await Future<void>.delayed(const Duration(milliseconds: 250));

    final name = username.trim().toLowerCase();
    if (password.isEmpty || !usernames.contains(name)) {
      throw const ApiError(status: 401, message: 'BAD_CREDENTIALS');
    }

    return AuthSessionData(
      token: 'mock-session-$name',
      username: name,
      role: roleFromUsername(name),
    );
  }
}

/// Reads the `role` claim of a JWT without verifying the signature.
///
/// Verification belongs to the Gateway; the app only needs the claim to pick
/// the right shell after sign-in. Returns null when the token is not a JWT with
/// a known role.
AppRole? roleFromToken(String token) {
  final parts = token.split('.');
  if (parts.length != 3) return null;

  try {
    final payload = utf8.decode(base64Url.decode(base64Url.normalize(parts[1])));
    final claims = jsonDecode(payload);
    if (claims is! Map) return null;
    return AppRole.fromApiRole('${claims['role']}');
  } on FormatException {
    return null;
  }
}

/// Last-resort mapping when the token cannot be decoded (configured usernames
/// can differ, so the JWT claim always wins when it is present).
AppRole roleFromUsername(String username) =>
    switch (username.trim().toLowerCase()) {
      'staff' => AppRole.centre,
      'hopital' || 'hospital' => AppRole.hospital,
      'admin' => AppRole.admin,
      _ => AppRole.donor,
    };
