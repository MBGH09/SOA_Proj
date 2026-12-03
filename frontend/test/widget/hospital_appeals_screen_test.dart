import 'package:blood_network/app/theme/app_theme.dart';
import 'package:blood_network/core/providers/appeal_providers.dart';
import 'package:blood_network/data/models/appeal.dart';
import 'package:blood_network/data/models/blood_component.dart';
import 'package:blood_network/data/models/blood_group.dart';
import 'package:blood_network/data/repositories/appeal_repository.dart';
import 'package:blood_network/features/hospital/presentation/screens/hospital_appeals_screen.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeAppeals implements AppealRepository {
  _FakeAppeals(this.items);

  final List<Appeal> items;

  @override
  Future<List<Appeal>> fetchOpenAppeals() async =>
      items.where((appeal) => appeal.isOpen).toList(growable: false);

  @override
  Future<List<Appeal>> fetchAppeals({String? status}) async => items;

  @override
  Future<Appeal> open({
    required BloodGroup bloodGroup,
    required BloodComponent component,
    String? centreId,
  }) async {
    final appeal = Appeal(
      id: 'new-appeal',
      bloodGroup: bloodGroup.code,
      bloodGroupLabel: bloodGroup.label,
      component: component.label,
      place: centreId == null || centreId.isEmpty
          ? 'National network'
          : centreId,
      openedLabel: 'Opened just now',
    );
    items.insert(0, appeal);
    return appeal;
  }

  @override
  Future<Appeal> close(String id) async {
    final index = items.indexWhere((appeal) => appeal.id == id);
    items[index] = items[index].copyWith(status: 'FERME');
    return items[index];
  }
}

Appeal _appeal({String status = 'OUVERT'}) => Appeal(
  id: 'appel-1',
  bloodGroup: BloodGroup.oNeg.code,
  bloodGroupLabel: BloodGroup.oNeg.label,
  component: BloodComponent.redCells.label,
  place: 'CRTS Sfax',
  openedLabel: 'Opened 1 Dec · 10:00',
  status: status,
);

Future<void> _pump(WidgetTester tester, AppealRepository repository) async {
  await tester.pumpWidget(
    ProviderScope(
      overrides: [appealRepositoryProvider.overrideWithValue(repository)],
      child: MaterialApp(
        theme: AppTheme.light,
        home: const Scaffold(body: HospitalAppealsScreen()),
      ),
    ),
  );
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('lists appeals and opens the create dialog', (tester) async {
    await _pump(tester, _FakeAppeals([_appeal()]));

    expect(find.text('Blood appeals'), findsOneWidget);
    expect(find.text('Open an appeal'), findsOneWidget);
    expect(find.textContaining('CRTS Sfax'), findsOneWidget);
    expect(find.text('Open'), findsOneWidget);

    await tester.tap(find.text('Open an appeal'));
    await tester.pumpAndSettle();

    expect(find.text('BLOOD GROUP'), findsOneWidget);
    expect(find.text('COMPONENT'), findsOneWidget);
    expect(find.text('Open appeal'), findsOneWidget);
  });

  testWidgets('asks before closing an open appeal', (tester) async {
    await _pump(tester, _FakeAppeals([_appeal()]));

    await tester.tap(find.text('Close appeal'));
    await tester.pumpAndSettle();

    expect(find.text('Close this appeal?'), findsOneWidget);
  });

  testWidgets('a closed appeal has no close action', (tester) async {
    await _pump(tester, _FakeAppeals([_appeal(status: 'FERME')]));

    expect(find.text('Closed'), findsOneWidget);
    expect(find.text('Close appeal'), findsNothing);
  });
}
