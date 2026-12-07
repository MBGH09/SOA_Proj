import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../app/theme/tokens/color_tokens.dart';
import '../../../../app/theme/tokens/spacing_tokens.dart';
import '../../../../app/theme/tokens/typography_tokens.dart';
import '../../../../core/auth/auth_providers.dart';
import '../../../../core/config/app_config.dart';
import '../../../../core/errors/api_error.dart';
import '../../../../shared/widgets/app_buttons.dart';
import '../../../../shared/widgets/app_card.dart';
import '../../../../shared/widgets/app_text_field.dart';

/// Sign-in page for the live Gateway (S1-09 / S2-07).
///
/// It is the only entry point when `USE_MOCKS=false`: the token is kept in
/// memory, attached to every Gateway call, and the JWT `role` claim decides the
/// area the session opens.
class LoginScreen extends ConsumerStatefulWidget {
  const LoginScreen({super.key});

  @override
  ConsumerState<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends ConsumerState<LoginScreen> {
  final _username = TextEditingController();
  final _password = TextEditingController();
  final _errors = <String, String>{};
  String? _formError;
  bool _prefilledFromRoute = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_prefilledFromRoute) return;
    _prefilledFromRoute = true;
    String? prefill;
    try {
      prefill = GoRouterState.of(context).uri.queryParameters['username'];
    } catch (_) {
      // No GoRouter above this widget (for example in a widget test).
      prefill = null;
    }
    if (prefill != null && prefill.isNotEmpty) {
      _username.text = prefill;
    }
  }

  @override
  void dispose() {
    _username.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final username = _username.text.trim();
    final password = _password.text;

    final fields = <String, String>{};
    if (username.isEmpty) fields['username'] = 'Enter your username.';
    if (password.isEmpty) fields['password'] = 'Enter your password.';

    if (fields.isNotEmpty) {
      setState(() {
        _errors
          ..clear()
          ..addAll(fields);
        _formError = null;
      });
      return;
    }

    setState(() {
      _errors.clear();
      _formError = null;
    });

    try {
      await ref
          .read(authProvider.notifier)
          .signIn(username: username, password: password);
      // The router watches the session and redirects to the role's area.
    } on ApiError catch (error) {
      if (!mounted) return;
      setState(() => _formError = _messageFor(error));
    } catch (_) {
      if (!mounted) return;
      setState(
        () => _formError =
            'The Gateway did not answer. Check that the stack is running.',
      );
    }
  }

  String _messageFor(ApiError error) => switch (error.status) {
    400 => 'Enter your username and password.',
    401 => 'Wrong username or password.',
    403 => 'This account is not allowed to sign in.',
    503 || 504 =>
      'The Gateway is not reachable. Start the stack and try again.',
    _ => apiMessageFor(error),
  };

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.sizeOf(context).width >= AppBreakpoints.wide;
    final signingIn = ref.watch(
      authProvider.select((state) => state.signingIn),
    );
    final text = AppTypography.textTheme;

    return Scaffold(
      backgroundColor: AppColors.surface,
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: EdgeInsets.symmetric(
              horizontal: wide ? AppSpacing.page : AppSpacing.lg,
              vertical: AppSpacing.xxxl,
            ),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 460),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const Icon(
                    Icons.water_drop_outlined,
                    size: 40,
                    color: AppColors.onSurface,
                  ),
                  const SizedBox(height: AppSpacing.lg),
                  Text(
                    'National Blood Network',
                    textAlign: TextAlign.center,
                    style: wide
                        ? AppTypography.screenTitle
                        : AppTypography.screenTitleMobile,
                  ),
                  const SizedBox(height: AppSpacing.sm),
                  Text(
                    AppConfig.useMocks
                        ? 'Demo sign-in. Use donor, staff, hopital or admin; the '
                              'username decides the area and no server is '
                              'contacted.'
                        : 'Sign in to the live Gateway. Use a demo account, or a '
                              'registered donor\'s 8-digit CIN with the password '
                              'chosen at registration.',
                    textAlign: TextAlign.center,
                    style: text.bodyMedium?.copyWith(
                      color: AppColors.onSurfaceVariant,
                    ),
                  ),
                  const SizedBox(height: AppSpacing.xl),
                  AppCard(
                    padding: const EdgeInsets.all(AppSpacing.xl),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        if (AppConfig.useMocks) ...[
                          const _ModeBanner(),
                          const SizedBox(height: AppSpacing.lg),
                        ],
                        if (_formError != null) ...[
                          _ErrorBanner(message: _formError!),
                          const SizedBox(height: AppSpacing.lg),
                        ],
                        AppTextField(
                          label: 'USERNAME',
                          controller: _username,
                          hint: 'hopital · or your 8-digit CIN',
                          autofillHints: const [AutofillHints.username],
                          textInputAction: TextInputAction.next,
                          enabled: !signingIn,
                          errorText: _errors['username'],
                          onChanged: (_) => _clear('username'),
                        ),
                        const SizedBox(height: AppSpacing.md),
                        AppTextField(
                          label: 'PASSWORD',
                          controller: _password,
                          hint: 'Your password',
                          obscureText: true,
                          autofillHints: const [AutofillHints.password],
                          textInputAction: TextInputAction.done,
                          enabled: !signingIn,
                          errorText: _errors['password'],
                          onChanged: (_) => _clear('password'),
                          onSubmitted: (_) => _submit(),
                        ),
                        const SizedBox(height: AppSpacing.xl),
                        AppFilledButton(
                          label: signingIn ? 'Signing in...' : 'Sign in',
                          onPressed: signingIn ? null : _submit,
                          height: wide ? 44 : 48,
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: AppSpacing.lg),
                  Text(
                    AppConfig.useMocks
                        ? 'Demo accounts: donor, staff, hopital, admin. Any '
                              'non-empty password is accepted; the area comes '
                              'from the username.'
                        : 'The four demo accounts (donor, staff, hopital, admin) '
                              'are configured in the Gateway environment. A '
                              'registered donor signs in with its 8-digit CIN '
                              'as username and the password chosen at '
                              'registration. The token lasts one hour.',
                    textAlign: TextAlign.center,
                    style: text.bodySmall?.copyWith(
                      color: AppColors.onSurfaceVariant,
                    ),
                  ),
                  if (AppConfig.useMocks) ...[
                    const SizedBox(height: AppSpacing.sm),
                    Text(
                      'Demo mode signs in offline. Restart with '
                      '--dart-define=USE_MOCKS=false to test the Gateway.',
                      textAlign: TextAlign.center,
                      style: text.bodySmall?.copyWith(
                        color: AppColors.warning,
                      ),
                    ),
                  ],
                  const SizedBox(height: AppSpacing.md),
                  TextButton(
                    onPressed: () => context.go('/donor/register'),
                    child: const Text('New donor? Create an account'),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  void _clear(String field) {
    if (!_errors.containsKey(field) && _formError == null) return;
    setState(() {
      _errors.remove(field);
      _formError = null;
    });
  }
}

class _ModeBanner extends StatelessWidget {
  const _ModeBanner();

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.warningContainer,
        borderRadius: BorderRadius.circular(AppRadius.small),
        border: Border.all(color: AppColors.warning),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            Icons.science_outlined,
            size: 18,
            color: AppColors.warning,
          ),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Text(
              'Demo mode (USE_MOCKS=true). This form signs in offline. To test '
              'the real Gateway login, restart with '
              '--dart-define=USE_MOCKS=false.',
              style: AppTypography.textTheme.bodySmall?.copyWith(
                color: AppColors.onWarningContainer,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _ErrorBanner extends StatelessWidget {
  const _ErrorBanner({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.errorContainer,
        borderRadius: BorderRadius.circular(AppRadius.small),
        border: Border.all(color: AppColors.error),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(Icons.error_outline, size: 18, color: AppColors.error),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Text(
              message,
              style: AppTypography.textTheme.bodySmall?.copyWith(
                color: AppColors.onErrorContainer,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
