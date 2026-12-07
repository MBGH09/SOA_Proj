import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../app/theme/tokens/color_tokens.dart';
import '../../app/theme/tokens/spacing_tokens.dart';
import '../../app/theme/tokens/typography_tokens.dart';
import '../../core/auth/auth_providers.dart';

/// Top-bar control of a signed-in session (S1-09).
///
/// The demo role switcher is replaced by the identity the Gateway token
/// carries: the user cannot change area without signing out.
class AccountMenu extends ConsumerWidget {
  const AccountMenu({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final auth = ref.watch(authProvider);
    final text = AppTypography.textTheme;
    final wide = MediaQuery.sizeOf(context).width >= AppBreakpoints.wide;

    // Public donor pages (register, eligibility) render the shell without a
    // token; the account control then offers the way back to the sign-in page.
    if (!auth.isSignedIn) {
      return SizedBox(
        height: 48,
        child: OutlinedButton.icon(
          onPressed: () => context.go('/login'),
          icon: const Icon(Icons.login, size: 18),
          label: Text(wide ? 'Sign in' : 'In'),
          style: OutlinedButton.styleFrom(
            foregroundColor: AppColors.onSurface,
            side: const BorderSide(color: AppColors.outline),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(AppRadius.card),
            ),
            textStyle: text.labelLarge,
          ),
        ),
      );
    }

    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (wide && auth.username != null) ...[
          Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(auth.username!, style: text.titleSmall),
              Text(
                auth.role.label,
                style: text.labelSmall?.copyWith(
                  color: AppColors.onSurfaceVariant,
                ),
              ),
            ],
          ),
          const SizedBox(width: AppSpacing.sm),
        ],
        SizedBox(
          height: 48,
          child: OutlinedButton.icon(
            onPressed: () => ref.read(authProvider.notifier).signOut(),
            icon: const Icon(Icons.logout, size: 18),
            label: Text(wide ? 'Sign out' : 'Out'),
            style: OutlinedButton.styleFrom(
              foregroundColor: AppColors.onSurface,
              side: const BorderSide(color: AppColors.outline),
              shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(AppRadius.card),
              ),
              textStyle: text.labelLarge,
            ),
          ),
        ),
      ],
    );
  }
}
