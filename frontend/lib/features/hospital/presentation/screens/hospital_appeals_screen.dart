import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../app/theme/tokens/color_tokens.dart';
import '../../../../app/theme/tokens/spacing_tokens.dart';
import '../../../../app/theme/tokens/typography_tokens.dart';
import '../../../../core/errors/api_error.dart';
import '../../../../core/providers/appeal_providers.dart';
import '../../../../data/models/appeal.dart';
import '../../../../data/models/blood_component.dart';
import '../../../../data/models/blood_group.dart';
import '../../../../shared/widgets/app_badge.dart';
import '../../../../shared/widgets/app_buttons.dart';
import '../../../../shared/widgets/app_card.dart';
import '../../../../shared/widgets/app_confirm_dialog.dart';
import '../../../../shared/widgets/app_empty_state.dart';
import '../../../../shared/widgets/app_error_state.dart';
import '../../../../shared/widgets/app_loading_state.dart';
import '../../../../shared/widgets/app_page_header.dart';
import '../../../../shared/widgets/app_select_field.dart';
import '../../../../shared/widgets/app_snack_bar.dart';
import '../../../../shared/widgets/app_text_field.dart';
import '../../../../shared/widgets/blood_group_tile.dart';

/// Hospital view of the public appeals (S6-07).
///
/// Lists every appeal, opens a manual one and closes an open one. The donor
/// screen reads the same repository, so a new appeal appears there too.
class HospitalAppealsScreen extends ConsumerStatefulWidget {
  const HospitalAppealsScreen({super.key});

  @override
  ConsumerState<HospitalAppealsScreen> createState() =>
      _HospitalAppealsScreenState();
}

class _HospitalAppealsScreenState extends ConsumerState<HospitalAppealsScreen> {
  Future<void> _open() async {
    final created = await showDialog<Appeal>(
      context: context,
      builder: (context) => const _OpenAppealDialog(),
    );
    if (created == null || !mounted) return;
    showAppSnack(
      context,
      'Appeal opened for ${created.bloodGroup} ${created.component}.',
      tone: AppSnackTone.success,
    );
  }

  Future<void> _close(Appeal appeal) async {
    final confirmed = await showAppConfirm(
      context,
      title: 'Close this appeal?',
      message:
          '${appeal.bloodGroup} ${appeal.component} at ${appeal.place} stops '
          'appearing to donors.',
      confirmLabel: 'Close appeal',
    );
    if (!confirmed || !mounted) return;

    try {
      await ref.read(appealRepositoryProvider).close(appeal.id);
      ref.invalidate(allAppealsProvider);
      ref.invalidate(openAppealsProvider);
      if (!mounted) return;
      showAppSnack(context, 'Appeal closed.');
    } on ApiError catch (error) {
      if (!mounted) return;
      showAppSnack(context, apiMessageFor(error), tone: AppSnackTone.critical);
    }
  }

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.sizeOf(context).width >= AppBreakpoints.wide;
    final appeals = ref.watch(allAppealsProvider);

    return RefreshIndicator(
      onRefresh: () async {
        ref.invalidate(allAppealsProvider);
        await ref.read(allAppealsProvider.future);
      },
      child: SingleChildScrollView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: wide
            ? const EdgeInsets.fromLTRB(
                AppSpacing.page,
                28,
                AppSpacing.page,
                AppSpacing.xxxl,
              )
            : const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AppPageHeader(
              wide: wide,
              title: 'Blood appeals',
              subtitle:
                  'Public calls for one blood group and component. Donors see '
                  'the open ones on their appeals screen.',
            ),
            const SizedBox(height: AppSpacing.lg),
            SizedBox(
              width: wide ? 220 : double.infinity,
              child: AppFilledButton(
                label: 'Open an appeal',
                onPressed: _open,
              ),
            ),
            const SizedBox(height: AppSpacing.xl),
            appeals.when(
              loading: () =>
                  const AppLoadingState(label: 'Loading appeals...'),
              error: (error, stackTrace) => AppErrorState(
                title: 'We could not load the appeals',
                message: error is ApiError
                    ? apiMessageFor(error)
                    : 'Check your connection and try again.',
                onRetry: () => ref.invalidate(allAppealsProvider),
              ),
              data: (list) {
                if (list.isEmpty) {
                  return const AppEmptyState(
                    title: 'No appeal yet',
                    message:
                        'Open an appeal when a group runs short, or wait for '
                        'one to open automatically on a shortage.',
                    icon: Icons.campaign_outlined,
                  );
                }
                return Column(
                  children: [
                    for (var i = 0; i < list.length; i++) ...[
                      if (i > 0) const SizedBox(height: AppSpacing.md),
                      _AppealCard(
                        appeal: list[i],
                        onClose: () => _close(list[i]),
                      ),
                    ],
                  ],
                );
              },
            ),
            const SizedBox(height: AppSpacing.xl),
            Text(
              'An appeal opens automatically when a request cannot be '
              'supplied. Closing it is idempotent: a closed appeal stays '
              'closed.',
              style: AppTypography.textTheme.bodySmall?.copyWith(
                color: AppColors.onSurfaceVariant,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _AppealCard extends StatelessWidget {
  const _AppealCard({required this.appeal, required this.onClose});

  final Appeal appeal;
  final VoidCallback onClose;

  @override
  Widget build(BuildContext context) {
    final text = AppTypography.textTheme;

    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              BloodGroupTile(
                group: appeal.bloodGroup,
                label: appeal.bloodGroupLabel,
                critical: appeal.isCritical,
              ),
              const SizedBox(width: AppSpacing.lg),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '${appeal.component} · ${appeal.place}',
                      style: text.titleMedium,
                    ),
                    const SizedBox(height: 4),
                    Text(
                      appeal.openedLabel,
                      style: text.bodySmall?.copyWith(
                        color: AppColors.onSurfaceVariant,
                      ),
                    ),
                    const SizedBox(height: AppSpacing.sm),
                    AppBadge(
                      label: appeal.isOpen ? 'Open' : 'Closed',
                      tone: appeal.isOpen
                          ? AppBadgeTone.success
                          : AppBadgeTone.neutral,
                    ),
                  ],
                ),
              ),
            ],
          ),
          if (appeal.isOpen) ...[
            const SizedBox(height: AppSpacing.md),
            AppOutlinedButton(
              label: 'Close appeal',
              onPressed: onClose,
              height: 40,
            ),
          ],
        ],
      ),
    );
  }
}

class _OpenAppealDialog extends ConsumerStatefulWidget {
  const _OpenAppealDialog();

  @override
  ConsumerState<_OpenAppealDialog> createState() => _OpenAppealDialogState();
}

class _OpenAppealDialogState extends ConsumerState<_OpenAppealDialog> {
  final _centre = TextEditingController();
  BloodGroup _group = BloodGroup.oNeg;
  BloodComponent _component = BloodComponent.redCells;
  bool _sending = false;
  String? _error;

  @override
  void dispose() {
    _centre.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_sending) return;
    setState(() {
      _sending = true;
      _error = null;
    });

    try {
      final appeal = await ref
          .read(appealRepositoryProvider)
          .open(
            bloodGroup: _group,
            component: _component,
            centreId: _centre.text,
          );
      ref.invalidate(allAppealsProvider);
      ref.invalidate(openAppealsProvider);
      if (!mounted) return;
      Navigator.of(context).pop(appeal);
    } on ApiError catch (error) {
      if (!mounted) return;
      setState(() {
        _sending = false;
        _error = apiMessageFor(error);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final text = AppTypography.textTheme;

    return AlertDialog(
      backgroundColor: AppColors.surfaceContainerLowest,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadius.card),
        side: const BorderSide(color: AppColors.outline),
      ),
      title: Text('Open an appeal', style: text.titleMedium),
      content: SizedBox(
        width: double.maxFinite,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'The appeal asks donors for one group and component. The target '
              'centre is optional.',
              style: text.bodyMedium?.copyWith(
                color: AppColors.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: AppSpacing.lg),
            AppSelectField<BloodGroup>(
              label: 'BLOOD GROUP',
              value: _group,
              items: BloodGroup.values,
              labelOf: (group) => group.code,
              onSelected: (group) => setState(() => _group = group),
            ),
            const SizedBox(height: AppSpacing.md),
            AppSelectField<BloodComponent>(
              label: 'COMPONENT',
              value: _component,
              items: BloodComponent.values,
              labelOf: (component) => component.label,
              onSelected: (component) =>
                  setState(() => _component = component),
            ),
            const SizedBox(height: AppSpacing.md),
            AppTextField(
              label: 'TARGET CENTRE (OPTIONAL)',
              controller: _centre,
              hint: 'e.g. CRTS Sfax',
            ),
            if (_error != null) ...[
              const SizedBox(height: AppSpacing.sm),
              Text(
                _error!,
                style: text.bodySmall?.copyWith(color: AppColors.error),
              ),
            ],
          ],
        ),
      ),
      actionsPadding: const EdgeInsets.fromLTRB(
        AppSpacing.lg,
        0,
        AppSpacing.lg,
        AppSpacing.lg,
      ),
      actions: [
        TextButton(
          onPressed: _sending ? null : () => Navigator.of(context).pop(),
          style: TextButton.styleFrom(
            foregroundColor: AppColors.onSurface,
            textStyle: text.labelLarge,
          ),
          child: const Text('Cancel'),
        ),
        SizedBox(
          width: 180,
          child: AppFilledButton(
            label: _sending ? 'Opening...' : 'Open appeal',
            onPressed: _sending ? null : _submit,
          ),
        ),
      ],
    );
  }
}
