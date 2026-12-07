import 'package:blood_network/core/errors/api_error.dart';
import 'package:blood_network/data/models/blood_component.dart';
import 'package:blood_network/data/models/blood_group.dart';
import 'package:blood_network/data/models/blood_request.dart';
import 'package:blood_network/data/models/stock_level.dart';
import 'package:blood_network/data/remote/live_request_repository.dart';
import 'package:blood_network/data/remote/live_stock_repository.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fake_demandes_api.dart';

void main() {
  final apiRequest = <String, dynamic>{
    'id': 'req-1',
    'hopitalId': 'HOP-1',
    'hopitalNom': 'Hospital',
    'patientRef': 'PAT001',
    'motif': 'URGENCE',
    'groupeSanguin': 'A_POS',
    'composant': 'CGR',
    'quantitePoches': 2,
    'urgence': 'CRITIQUE',
    'statut': 'APPROVISIONNEMENT_EN_COURS',
    'referenceApprovisionnement': 'APP-1',
    'compensationDemandee': null,
    'compensationRecue': 0,
    'dateCreation': '2026-11-27T09:00:00Z',
  };

  test(
    'live request repository posts contract JSON and maps the response',
    () async {
      final api = FakeDemandesApi()..requestRows = [apiRequest];
      final repository = LiveRequestRepository(api);
      final request = await repository.create(
        const BloodRequestDraft(
          patientRef: 'PAT001',
          reason: RequestReason.emergency,
          bloodGroup: BloodGroup.aPos,
          component: BloodComponent.redCells,
          units: 2,
          urgency: RequestUrgency.critical,
          note: 'not in contract',
        ),
      );

      expect(api.createdBody, containsPair('patientRef', 'PAT001'));
      expect(api.createdBody, isNot(contains('note')));
      expect(request.id, 'req-1');
      expect(request.status, RequestStatus.supplying);
      expect(request.estimatedMinutes, isNull);
    },
  );

  test('invalid request does not call the Gateway (R11/R19)', () async {
    final api = FakeDemandesApi()..requestRows = [apiRequest];
    final repository = LiveRequestRepository(api);

    await expectLater(
      repository.create(
        const BloodRequestDraft(
          patientRef: 'PAT-001',
          reason: RequestReason.surgery,
          bloodGroup: BloodGroup.oPos,
          component: BloodComponent.redCells,
          units: 0,
          urgency: RequestUrgency.normal,
        ),
      ),
      throwsA(isA<ApiError>().having((error) => error.status, 'status', 400)),
    );
    expect(api.createdBody, isNull);
  });

  test('live request detail maps the recorded compensations', () async {
    final api = FakeDemandesApi()
      ..requestRows = [apiRequest]
      ..compensationRows = [
        {
          'id': 'comp-1',
          'demandeId': 'req-1',
          'numeroCertificat': 'CERT-1',
          'dateEnregistrement': '2026-11-27T10:00:00Z',
          'compensationRecue': 1,
        },
      ];
    final repository = LiveRequestRepository(api);
    final request = await repository.byId('req-1');

    expect(request.certificates, hasLength(1));
    expect(request.certificates.single.number, 'CERT-1');
    expect(request.certificates.single.valid, isTrue);
  });

  test('adding a certificate returns the refreshed request', () async {
    final api = FakeDemandesApi()
      ..requestRows = [apiRequest]
      ..compensationRows = [
        {
          'id': 'comp-1',
          'demandeId': 'req-1',
          'numeroCertificat': 'CERT-9',
          'dateEnregistrement': '2026-11-27T10:00:00Z',
          'compensationRecue': 1,
        },
      ];
    final repository = LiveRequestRepository(api);
    final request = await repository.addCompensation('req-1', 'CERT-9');

    expect(request.certificates.single.number, 'CERT-9');
  });

  test('live stock reads levels and writes alert thresholds', () async {
    final api = FakeDemandesApi()
      ..stockRows = [
        {
          'lieuId': 'HOP-1',
          'lieuNom': 'CHU Habib Bourguiba Sfax',
          'groupeSanguin': 'O_NEG',
          'composant': 'CGR',
          'quantite': 2,
          'reserve': 1,
          'enTransit': 0,
          'enQualification': 3,
          'seuilAlerte': 5,
          'niveau': 'BAS',
          'timestamp': '2026-11-27T09:00:00Z',
        },
      ];
    final repository = LiveStockRepository(api);
    final snapshot = await repository.snapshot('HOP-1');

    expect(snapshot.site.name, 'CHU Habib Bourguiba Sfax');
    expect(snapshot.levels.single.isLow, isTrue);
    expect(snapshot.levels.single.quantity, 2);
    expect(snapshot.stats.reserved, 1);
    expect(snapshot.stats.inQualification, 3);

    await repository.saveThresholds('HOP-1', [
      const ThresholdRule(
        bloodGroup: BloodGroup.oNeg,
        component: BloodComponent.redCells,
        threshold: 6,
        current: 2,
      ),
    ]);
    expect(api.updatedThresholds, hasLength(1));
    expect(api.updatedThresholds!.single, {
      'groupeSanguin': 'O_NEG',
      'composant': 'CGR',
      'seuilAlerte': 6,
    });
  });
}
