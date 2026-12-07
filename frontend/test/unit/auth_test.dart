import 'dart:convert';

import 'package:blood_network/core/auth/auth_api.dart';
import 'package:blood_network/core/constants/app_role.dart';
import 'package:blood_network/core/errors/api_error.dart';
import 'package:flutter_test/flutter_test.dart';

String _jwt(Map<String, dynamic> claims) {
  String part(Map<String, dynamic> value) =>
      base64Url.encode(utf8.encode(jsonEncode(value))).replaceAll('=', '');
  return '${part({'alg': 'HS256'})}.${part(claims)}.signature';
}

void main() {
  group('JWT role', () {
    test('reads the official role claim', () {
      expect(
        roleFromToken(_jwt({'sub': 'hopital', 'role': 'HOPITAL'})),
        AppRole.hospital,
      );
      expect(
        roleFromToken(_jwt({'sub': 'staff', 'role': 'STAFF_CENTRE'})),
        AppRole.centre,
      );
    });

    test('falls back to the username when the token is opaque', () {
      expect(roleFromToken('not-a-jwt'), isNull);
      expect(roleFromUsername('staff'), AppRole.centre);
      expect(roleFromUsername('hopital'), AppRole.hospital);
      expect(roleFromUsername('admin'), AppRole.admin);
      expect(roleFromUsername('someone-else'), AppRole.donor);
    });

    test('an unknown role claim is ignored', () {
      expect(roleFromToken(_jwt({'role': 'SUPERUSER'})), isNull);
    });
  });

  group('offline demo sign-in', () {
    final api = MockAuthApi();

    test('maps the four demo usernames to their areas', () async {
      expect(
        (await api.login(username: 'hopital', password: 'x')).role,
        AppRole.hospital,
      );
      expect(
        (await api.login(username: 'staff', password: 'x')).role,
        AppRole.centre,
      );
      expect(
        (await api.login(username: 'donor', password: 'x')).role,
        AppRole.donor,
      );
      expect(
        (await api.login(username: 'admin', password: 'x')).role,
        AppRole.admin,
      );
    });

    test('refuses an unknown username or an empty password', () async {
      expect(
        api.login(username: 'ghost', password: 'x'),
        throwsA(isA<ApiError>()),
      );
      expect(
        api.login(username: 'donor', password: ''),
        throwsA(isA<ApiError>()),
      );
    });
  });

  group('area access', () {    test('a role only opens its own area', () {
      expect(AppRole.donor.canAccess(AppRole.donor), isTrue);
      expect(AppRole.donor.canAccess(AppRole.centre), isFalse);
      expect(AppRole.hospital.canAccess(AppRole.centre), isFalse);
    });

    test('admin keeps access to every area for the demo', () {
      for (final area in AppRole.values) {
        expect(AppRole.admin.canAccess(area), isTrue);
      }
    });
  });
}
