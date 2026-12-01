/// Build-time configuration (study §16, step S1-02).
///
/// No URL, port or flag is compiled into a screen: the app reads them from
/// `--dart-define`, so the same build can run on mocks or through the Gateway.
///
/// ```powershell
/// flutter run -d chrome --dart-define=USE_MOCKS=true
/// flutter run -d chrome --dart-define=USE_MOCKS=false `
///   --dart-define=API_BASE_URL=http://localhost:8080
/// ```
abstract final class AppConfig {
  /// `true` (the default) serves every call from the mock repositories.
  static const bool useMocks = bool.fromEnvironment(
    'USE_MOCKS',
    defaultValue: true,
  );

  /// Single entry point: the Gateway, never a service directly.
  static const String apiBaseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'http://localhost:8080',
  );

  /// The hospital and centre the demo session belongs to.
  ///
  /// There is no sign-in screen yet, so the live repositories address the same
  /// demo identities as the mock fixtures. They stay build-time values, like
  /// the URL, so no screen hard-codes them.
  static const String hospitalId = String.fromEnvironment(
    'HOSPITAL_ID',
    defaultValue: 'HOP-SFX-01',
  );
  static const String hospitalName = String.fromEnvironment(
    'HOSPITAL_NAME',
    defaultValue: 'CHU Habib Bourguiba Sfax',
  );
  static const String centreId = String.fromEnvironment(
    'CENTRE_ID',
    defaultValue: '1',
  );

  /// Maximum donor age (rule R1), overridable via `--dart-define=AGE_MAX=...`.
  static const int ageMax = int.fromEnvironment('AGE_MAX', defaultValue: 70);

  static const Duration connectTimeout = Duration(seconds: 5);
  static const Duration receiveTimeout = Duration(seconds: 15);
}