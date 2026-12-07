import 'package:blood_network/core/errors/api_error.dart';
import 'package:blood_network/core/session/donor_session.dart';
import 'package:blood_network/core/time/clock.dart';
import 'package:blood_network/data/models/blood_group.dart';
import 'package:blood_network/data/models/centre_day.dart';
import 'package:blood_network/data/models/visit.dart';
import 'package:blood_network/data/remote/live_visit_repository.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fake_demandes_api.dart';
import '../support/fake_donneurs_api.dart';

/// S1-05: the centre screens read the Gateway visits, open a walk-in, complete
/// reception, refuse a donor and close an absent appointment.
void main() {
  final now = DateTime(2026, 11, 27, 10, 0);

  Map<String, dynamic> donor({String cin = '09123456'}) => {
    'id': 7,
    'cin': cin,
    'nom': 'Ben Salah',
    'prenom': 'Amira',
    'groupeSanguin': 'O_NEG',
  };

  Map<String, dynamic> don({
    int id = 1,
    String etape = 'ACCUEIL',
    Map<String, dynamic>? rendezVous,
    String certificatStatut = 'A_EMETTRE',
  }) => {
    'id': id,
    'dateDebut': '2026-11-27T08:00:00',
    'donneur': donor(),
    'centre': {
      'id': 3,
      'nom': 'CHU Habib Bourguiba',
      'type': 'BANQUE_HOPITAL',
      'ville': 'Sfax',
    },
    'rendezVous': rendezVous,
    'etape': etape,
    'decision': null,
    'statutSynchro': 'SYNCHRONISE',
    'numeroDonNational': null,
    'certificatStatut': certificatStatut,
    'numeroCertificat': null,
    'dateCertificat': null,
  };

  Map<String, dynamic> appointment({
    required int id,
    String canal = 'EN_LIGNE',
    String debut = '2026-11-27T11:00:00',
    String fin = '2026-11-27T11:30:00',
  }) => {
    'id': id,
    'donneurId': 7,
    'centreId': 3,
    'creneauId': 100 + id,
    'canal': canal,
    'statut': 'PLANIFIE',
    'donneurNom': 'Amira Ben Salah',
    'centreNom': 'CHU Habib Bourguiba',
    'debut': debut,
    'fin': fin,
  };

  LiveVisitRepository repository(
    FakeDonneursApi api, {
    DonorSession? session,
    FakeDemandesApi? stock,
  }) => LiveVisitRepository(
    api,
    session: session ?? DonorSession(),
    centreId: '3',
    stockApi: stock,
    clock: FrozenClock(now),
  );

  test('today joins the visits, the appointments and the centre stock', () async {
    final api = FakeDonneursApi()
      ..centresResponse = [
        {'id': 3, 'nom': 'CHU Habib Bourguiba', 'type': 'BANQUE_HOPITAL'},
      ]
      ..donorResponse = donor()
      ..donsResponse = [
        don(id: 1),
        don(id: 2, etape: 'TERMINE', rendezVous: {'id': 5, 'canal': 'EN_LIGNE'}),
      ]
      ..onAppointments = ({statut, date, centreId}) => [
        // Linked to visit 2, so the agenda shows the visit, not the row.
        appointment(id: 5),
        // Ended without a visit: the no-show row offers "Close".
        appointment(
          id: 6,
          canal: 'SUR_PLACE',
          debut: '2026-11-27T08:00:00',
          fin: '2026-11-27T08:30:00',
        ),
        appointment(id: 7, debut: '2026-11-27T12:00:00', fin: '2026-11-27T12:30:00'),
      ];
    final stock = FakeDemandesApi()
      ..stockRows = [
        {
          'lieuId': 'lieu-chu-hbs',
          'lieuNom': 'CHU Habib Bourguiba Sfax',
          'groupeSanguin': 'O_NEG',
          'composant': 'CGR',
          'quantite': 2,
          'reserve': 1,
          'enQualification': 3,
          'seuilAlerte': 5,
          'niveau': 'BAS',
          'timestamp': '2026-11-27T09:00:00Z',
        },
      ];

    final day = await repository(api, stock: stock).today();

    expect(day.centreName, 'CHU Habib Bourguiba');
    expect(day.stats.booked, 4);
    expect(day.queue.single.reference, 'D-1');
    expect(day.queue.single.bloodGroup, BloodGroup.oNeg);
    expect(day.queue.single.waitingMinutes, 120);

    final byReference = {
      for (final row in day.agenda) row.reference: row,
    };
    expect(byReference.keys, containsAll(['D-1', 'RDV-6', 'RDV-7']));
    expect(byReference['RDV-6']!.status, AgendaStatus.absent);
    expect(byReference['RDV-7']!.status, AgendaStatus.waiting);
    expect(byReference['D-1']!.visitId, '1');

    expect(day.stock.single.bloodGroup, BloodGroup.oNeg);
    expect(day.stock.single.units, 2);
    expect(day.lowStockGroups, [BloodGroup.oNeg]);
  });

  test('today only shows the open visits on the board', () async {
    final api = FakeDonneursApi()
      ..donsResponse = [
        don(id: 1, etape: 'ACCUEIL'),
        don(id: 2, etape: 'ENTRETIEN_MEDICAL'),
        don(id: 3, etape: 'PRELEVEMENT'),
        don(id: 4, etape: 'REPOS'),
        don(id: 5, etape: 'TERMINE'),
        don(id: 6, etape: 'REFUSE'),
      ];

    final columns = await repository(api).board();

    expect(columns.map((column) => column.step), VisitStep.ordered);
    expect(columns.map((column) => column.visits.length), [1, 1, 1, 1]);
    expect(columns.first.visits.single.id, '1');
  });

  test('a receptionist opens a walk-in by resolving the CIN', () async {
    final api = FakeDonneursApi()
      ..onDonors = ({groupe, ville, cin, page, size}) => [donor(cin: cin!)];
    api.onCreateDon = (body) {
      expect(body, {
        'donneurId': 7,
        'centreId': 3,
        'cin': '09123456',
        'rendezVousId': 9,
      });
      return don();
    };

    final visit = await repository(api).start(
      cin: '09123456',
      rendezVousId: 'RDV-9',
    );

    expect(visit.id, '1');
    expect(visit.step, VisitStep.reception);
    expect(visit.channel, VisitChannel.walkIn);
  });

  test('reception sends the CIN and the questionnaire', () async {
    final api = FakeDonneursApi();
    api.onRecordReception = (id, body) {
      expect(id, '1');
      expect(body['cin'], '09123456');
      expect(body['questionnaire'], isA<String>());
      return don(etape: 'ENTRETIEN_MEDICAL');
    };

    final visit = await repository(api).recordReception(
      'D-1',
      cin: '09123456',
      questionnaire: const [
        VisitQuestion(label: 'Fever?', answer: false),
      ],
    );

    expect(visit.step, VisitStep.interview);
  });

  test('an unfit decision sends INAPTE and closes the visit', () async {
    final api = FakeDonneursApi();
    api.onRecordInterview = (id, body) {
      expect(id, '1');
      expect(body, {'decision': 'INAPTE'});
      return don(etape: 'REFUSE');
    };

    final visit = await repository(api).refuse('1');

    expect(visit.step, VisitStep.refused);
    expect(visit.isRefused, isTrue);
  });

  test('an absent appointment is closed and the day is reloaded', () async {
    final api = FakeDonneursApi()
      ..centresResponse = [
        {'id': 3, 'nom': 'CHU Habib Bourguiba', 'type': 'BANQUE_HOPITAL'},
      ];

    final day = await repository(api).markAbsent('RDV-42');

    expect(api.absentId, '42');
    expect(day, isA<CentreDay>());
  });

  test('without a donor id and an unknown CIN, start stops', () async {
    final api = FakeDonneursApi()..onDonors = ({groupe, ville, cin, page, size}) => [];

    await expectLater(
      repository(api).start(cin: '00000000'),
      throwsA(isA<ApiError>().having((e) => e.status, 'status', 404)),
    );
  });
}
