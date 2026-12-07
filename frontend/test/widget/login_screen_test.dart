import 'package:blood_network/app/theme/app_theme.dart';
import 'package:blood_network/core/auth/auth_api.dart';
import 'package:blood_network/core/auth/auth_providers.dart';
import 'package:blood_network/core/config/app_config.dart';
import 'package:blood_network/core/constants/app_role.dart';
import 'package:blood_network/core/errors/api_error.dart';
import 'package:blood_network/features/auth/presentation/screens/login_screen.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeAuthApi implements AuthApi {
  _FakeAuthApi({this.error});

  final ApiError? error;
  String? lastUsername;

  @override
  Future<AuthSessionData> login({
    required String username,
    required String password,
  }) async {
    lastUsername = username;
    final failure = error;
    if (failure != null) throw failure;
    return AuthSessionData(
      token: 'token',
      username: username,
      role: AppRole.hospital,
    );
  }
}

Future<ProviderContainer> _pumpLogin(
  WidgetTester tester,
  AuthApi api,
) async {
  final container = ProviderContainer(
    overrides: [authApiProvider.overrideWithValue(api)],
  );
  addTearDown(container.dispose);

  await tester.pumpWidget(
    UncontrolledProviderScope(
      container: container,
      child: MaterialApp(
        theme: AppTheme.light,
        home: const LoginScreen(),
      ),
    ),
  );
  await tester.pumpAndSettle();
  return container;
}

void main() {
  testWidgets('the form requires a username and a password', (tester) async {
    final api = _FakeAuthApi();
    final container = await _pumpLogin(tester, api);

    await tester.ensureVisible(find.text('Sign in'));
    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();

    expect(find.text('Enter your username.'), findsOneWidget);
    expect(find.text('Enter your password.'), findsOneWidget);
    expect(api.lastUsername, isNull);
    expect(container.read(authProvider).isSignedIn, isFalse);
  });

  testWidgets('a valid sign-in keeps the token and the role', (tester) async {
    final api = _FakeAuthApi();
    final container = await _pumpLogin(tester, api);

    await tester.enterText(find.byType(TextField).at(0), 'hopital');
    await tester.enterText(find.byType(TextField).at(1), 'change-me');
    await tester.ensureVisible(find.text('Sign in'));
    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();

    final session = container.read(authProvider);
    expect(api.lastUsername, 'hopital');
    expect(session.isSignedIn, isTrue);
    expect(session.token, 'token');
    expect(session.role, AppRole.hospital);
  });

  testWidgets('the sign-in page explains the active data source', (
    tester,
  ) async {
    await _pumpLogin(tester, _FakeAuthApi());

    if (AppConfig.useMocks) {
      expect(find.textContaining('Demo mode (USE_MOCKS=true)'), findsOneWidget);
    } else {
      expect(find.textContaining('Sign in to the live Gateway'), findsOneWidget);
    }
    expect(find.text('New donor? Create an account'), findsOneWidget);
  });

  testWidgets('a wrong password shows the plain-language error', (
    tester,
  ) async {
    final api = _FakeAuthApi(
      error: const ApiError(status: 401, message: 'BAD_CREDENTIALS'),
    );
    final container = await _pumpLogin(tester, api);

    await tester.enterText(find.byType(TextField).at(0), 'hopital');
    await tester.enterText(find.byType(TextField).at(1), 'wrong');
    await tester.ensureVisible(find.text('Sign in'));
    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();

    expect(find.text('Wrong username or password.'), findsOneWidget);
    expect(container.read(authProvider).isSignedIn, isFalse);
  });
}
