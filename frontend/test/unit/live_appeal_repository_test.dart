import 'package:blood_network/data/models/blood_component.dart';
import 'package:blood_network/data/models/blood_group.dart';
import 'package:blood_network/data/remote/live_appeal_repository.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fake_demandes_api.dart';

void main() {
  final contractAppeal = <String, dynamic>{
    'id': 'appel-1',
    'demandeId': null,
    'groupeSanguin': 'O_NEG',
    'composant': 'CGR',
    'centreCibleId': 'CRTS Sfax',
    'statut': 'OUVERT',
    'dateOuverture': '2026-12-01T10:00:00Z',
    'dateFermeture': null,
  };

  test('live appeals map the contract and read the open list', () async {
    final api = FakeDemandesApi()..appealRows = [contractAppeal];
    final repository = LiveAppealRepository(api);
    final appeals = await repository.fetchOpenAppeals();

    expect(appeals, hasLength(1));
    expect(appeals.single.bloodGroup, BloodGroup.oNeg.code);
    expect(appeals.single.component, BloodComponent.redCells.label);
    expect(appeals.single.place, 'CRTS Sfax');
    expect(appeals.single.isOpen, isTrue);
    expect(appeals.single.donorsNeeded, isNull);
    expect(appeals.single.openedLabel, startsWith('Opened '));
  });

  test('opening an appeal sends the group and component only', () async {
    final api = FakeDemandesApi()..appealRows = [contractAppeal];
    final repository = LiveAppealRepository(api);

    await repository.open(
      bloodGroup: BloodGroup.aPos,
      component: BloodComponent.plasma,
    );

    expect(api.openedAppealBody, containsPair('groupeSanguin', 'A_POS'));
    expect(api.openedAppealBody, containsPair('composant', 'PLASMA'));
    expect(api.openedAppealBody, isNot(contains('centreCibleId')));
  });

  test('closing an appeal maps the FERME status', () async {
    final api = FakeDemandesApi()
      ..appealRows = [
        {...contractAppeal, 'statut': 'FERME'},
      ];
    final repository = LiveAppealRepository(api);
    final closed = await repository.close('appel-1');

    expect(api.closedAppealId, 'appel-1');
    expect(closed.isOpen, isFalse);
  });
}
