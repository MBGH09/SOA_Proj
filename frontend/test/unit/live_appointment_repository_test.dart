import 'package:blood_network/core/session/donor_session.dart';
import 'package:blood_network/core/time/clock.dart';
import 'package:blood_network/data/models/appointment.dart';
import 'package:blood_network/data/remote/live_appointment_repository.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fake_donneurs_api.dart';

/// S1-02/S1-10: the booking flow reads the Gateway slots (next seven days) and
/// books with the contract's `creneauId` and `canal = EN_LIGNE`.
void main() {
  final now = DateTime(2026, 11, 27, 9, 0);

  Map<String, dynamic> slot({int id = 11}) => {
    'id': id,
    'centreId': 1,
    'debut': '2026-11-28T09:00:00',
    'fin': '2026-11-28T09:30:00',
    'capacite': 4,
    'placesRestantes': 2,
  };

  test('days build the next seven days from the contract slots', () async {
    final api = FakeDonneursApi()..onCreneaux = (centreId, date) => [slot()];
    final repository = LiveAppointmentRepository(
      api,
      DonorSession(),
      clock: FrozenClock(now),
    );

    final days = await repository.days(centreId: '1');

    expect(days.length, 7);
    expect(days.first.date, DateTime(2026, 11, 28));
    expect(days.first.times.single.start, '09:00');
    expect(days.first.times.single.placesLeft, 2);
  });

  test('book sends the matching creneau and EN_LIGNE', () async {
    final api = FakeDonneursApi();
    api.centresResponse = [
      {'id': 1, 'nom': 'CRTS Sfax', 'type': 'CRTS', 'ville': 'Sfax'},
    ];
    api.onCreneaux = (centreId, date) => [slot()];
    api.onCreateAppointment = (body) {
      expect(body['canal'], 'EN_LIGNE');
      expect(body['creneauId'], 11);
      expect(body['donneurId'], 7);
      expect(body['centreId'], 1);
      return {
        'id': 99,
        'donneurId': 7,
        'centreId': 1,
        'creneauId': 11,
        'canal': 'EN_LIGNE',
        'statut': 'PLANIFIE',
      };
    };
    final session = DonorSession()..donorId = '7';
    final repository = LiveAppointmentRepository(
      api,
      session,
      clock: FrozenClock(now),
    );

    final appointment = await repository.book(
      centreId: '1',
      startsAt: DateTime(2026, 11, 28, 9, 0),
    );

    expect(appointment.id, 'RDV-99');
    expect(appointment.centreName, 'CRTS Sfax');
    expect(appointment.status, AppointmentStatus.planned);
    expect(appointment.channel, BookingChannel.online);
  });

  test('an old appointment with an uncached slot is not dated today', () async {
    // `RendezVous` carries no slot start. When the slot is outside the local
    // window, the answer must stay unknown: falling back to `clock.now()` made
    // a donation from months ago look like it happened today.
    final api = FakeDonneursApi();
    api.centresResponse = [
      {'id': 1, 'nom': 'CRTS Sfax', 'type': 'CRTS', 'ville': 'Sfax'},
    ];
    api.onAppointments = ({statut, date, centreId}) => statut == 'TERMINE'
        ? [
            {
              'id': 42,
              'donneurId': 7,
              'centreId': 1,
              'creneauId': 777,
              'canal': 'EN_LIGNE',
              'statut': 'TERMINE',
            },
          ]
        : const [];
    final repository = LiveAppointmentRepository(
      api,
      DonorSession()..donorId = '7',
      clock: FrozenClock(now),
    );

    final past = await repository.past();
    final summary = await repository.summary();

    expect(past.single.startsAt, isNull);
    expect(summary.totalDonations, 1);
    expect(summary.lastDonation, isNull);
  });

  test('the contract start and centre name are used when present', () async {
    final api = FakeDonneursApi();
    api.onAppointments = ({statut, date, centreId}) => [
      {
        'id': 42,
        'donneurId': 7,
        'centreId': 1,
        'creneauId': 777,
        'canal': 'EN_LIGNE',
        'statut': 'PLANIFIE',
        'centreNom': 'CRTS Sfax',
        'debut': '2026-11-28T09:00:00',
        'fin': '2026-11-28T09:30:00',
      },
    ];
    final repository = LiveAppointmentRepository(
      api,
      DonorSession()..donorId = '7',
      clock: FrozenClock(now),
    );

    final upcoming = await repository.upcoming();

    expect(upcoming.single.startsAt, DateTime(2026, 11, 28, 9, 0));
    expect(upcoming.single.centreName, 'CRTS Sfax');
  });

  test('cancel calls the annuler operation, not a status patch', () async {
    final api = FakeDonneursApi();
    final repository = LiveAppointmentRepository(
      api,
      DonorSession()..donorId = '7',
      clock: FrozenClock(now),
    );

    await repository.cancel('42');

    expect(api.cancelledId, '42');
  });
}
