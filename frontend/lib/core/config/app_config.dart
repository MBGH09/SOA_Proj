import 'package:flutter/foundation.dart';

/// Build-time configuration (study §16, step S1-02).
///
/// No URL, port or flag is compiled into a screen: the app reads them from
/// `--dart-define`, so the same build can run on mocks or through the Gateway.
///
/// The default is the real product: every call goes to the Gateway. The offline
/// fixtures only serve an explicit demo build.
///
/// ```powershell
/// # Real product (default): the Docker stack must be up
/// flutter run -d chrome --web-port=3000
/// flutter run -d emulator-5554
///
/// # Offline demo fixtures
/// flutter run -d chrome --web-port=3000 --dart-define=USE_MOCKS=true
/// ```
abstract final class AppConfig {
  /// `false` (the default) sends every call to the Gateway.
  ///
  /// `--dart-define=USE_MOCKS=true` serves every call from the mock
  /// repositories instead, for a demo without a backend.
  static const bool useMocks = bool.fromEnvironment(
    'USE_MOCKS',
    defaultValue: false,
  );

  /// The features that really exist in the running backend.
  ///
  /// `USE_MOCKS=false` flips every repository to the Gateway by default. The
  /// list narrows that surface to a partial deployment; removing a feature
  /// explicitly is the only way to keep it on the demo fixtures.
  /// Override with `--dart-define=LIVE_FEATURES=donors,requests`.
  static const String liveFeatures = String.fromEnvironment(
    'LIVE_FEATURES',
    defaultValue:
        'donors,appointments,visits,deferrals,certificates,requests,appeals,stock',
  );

  /// Whether [feature] should use its Gateway-backed repository.
  static bool isLive(String feature) {
    if (useMocks) return false;
    return liveFeatures
        .split(',')
        .map((value) => value.trim())
        .where((value) => value.isNotEmpty)
        .contains(feature);
  }

  /// Single entry point: the Gateway, never a service directly.
  ///
  /// An Android emulator reaches the host machine through `10.0.2.2`, so that
  /// address is the default there; the web build, the desktop build and the
  /// iOS simulator use `localhost`. A physical phone passes the machine's LAN
  /// address with `--dart-define=API_BASE_URL=http://192.168.x.x:8080`.
  static const String _configuredApiBaseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: '',
  );

  static String get apiBaseUrl {
    if (_configuredApiBaseUrl.isNotEmpty) return _configuredApiBaseUrl;
    if (!kIsWeb && defaultTargetPlatform == TargetPlatform.android) {
      return 'http://10.0.2.2:8080';
    }
    return 'http://localhost:8080';
  }

  /// The identity the demo fixtures use.
  ///
  /// `HOP-SFX-01` is the key inside `lib/data/mock/fixtures/stock.json`, so the
  /// mock mode must keep it; the live identity below is the Don & Stock place
  /// id the Gateway token is scoped to.
  static const String hospitalId = String.fromEnvironment(
    'HOSPITAL_ID',
    defaultValue: 'HOP-SFX-01',
  );
  static const String hospitalName = String.fromEnvironment(
    'HOSPITAL_NAME',
    defaultValue: 'CHU Habib Bourguiba Sfax',
  );

  /// The hospital a live session belongs to.
  ///
  /// In live mode the id must be the Don & Stock place id of the hospital the
  /// token is scoped to (`lieu-chu-hbs` in `.env.example`); the Gateway sends
  /// that same value in `X-User-Hospital-Id`, and a mismatch is a 403 on a new
  /// request (R12/R13). `--dart-define=HOSPITAL_ID=...` overrides both
  /// identities, which is what the Docker image does.
  static const String liveHospitalId = String.fromEnvironment(
    'HOSPITAL_ID',
    defaultValue: 'lieu-chu-hbs',
  );
  static const String liveHospitalName = String.fromEnvironment(
    'HOSPITAL_NAME',
    defaultValue: 'CHU Habib Bourguiba Sfax',
  );
  /// The place the stock screens open on.
  ///
  /// The fixtures key their levels by [hospitalId]; the live service knows
  /// only the Don & Stock place ids, so a live stock build starts on
  /// [liveHospitalId].
  static String get stockSiteId =>
      isLive('stock') ? liveHospitalId : hospitalId;

  static const String centreId = String.fromEnvironment(
    'CENTRE_ID',
    defaultValue: '1',
  );

  /// Maximum donor age (rule R1), overridable via `--dart-define=AGE_MAX=...`.
  static const int ageMax = int.fromEnvironment('AGE_MAX', defaultValue: 70);

  static const Duration connectTimeout = Duration(seconds: 5);
  static const Duration receiveTimeout = Duration(seconds: 15);
}