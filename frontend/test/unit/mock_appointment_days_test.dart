import 'package:blood_network/core/time/clock.dart';
import 'package:blood_network/data/mock/mock_appointment_repository.dart';
import 'package:flutter_test/flutter_test.dart';

/// S1-01: the booking fixtures must offer the next seven days, not a frozen
/// week that goes stale (review finding P1).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final now = DateTime(2026, 11, 27, 10, 0);
  late MockAppointmentRepository repository;

  setUp(() => repository = MockAppointmentRepository(clock: FrozenClock(now)));

  test(
    'the booking flow offers seven upcoming days, all after today',
    () async {
      final days = await repository.days(centreId: 'C-SFAX');

      expect(days.length, 7);
      expect(days.first.date, DateTime(2026, 11, 28));
      expect(days.last.date, DateTime(2026, 12, 4));
      expect(
        days.every((day) => day.date.isAfter(DateTime(2026, 11, 27))),
        isTrue,
      );
      expect(days.any((day) => day.hasFreePlace), isTrue);
    },
  );

  test('moving an appointment also offers seven upcoming days', () async {
    final days = await repository.days(centreId: 'C-SFAX', forMove: true);

    expect(days.length, 7);
    expect(days.first.date, DateTime(2026, 11, 28));
  });

  test('the centre schedule starts today', () async {
    final days = await repository.centreDays(centreId: 'C-SFAX');

    expect(days.length, 7);
    expect(days.first.date, DateTime(2026, 11, 27));
  });

  test('the seeded upcoming appointments are moved to the next days', () async {
    final upcoming = await repository.upcoming();

    expect(upcoming, isNotEmpty);
    expect(
      upcoming.every((item) => item.startsAt!.isAfter(DateTime(2026, 11, 27))),
      isTrue,
    );

    final summary = await repository.summary();
    expect(summary.nextAt, upcoming.first.startsAt);
  });

  test('a slot created by staff is offered to donor booking (R21)', () async {
    final date = DateTime(2026, 11, 28);

    await repository.createSlots(
      centreId: 'C-SFAX',
      date: date,
      from: '16:00',
      to: '17:00',
      capacity: 3,
    );

    final staffDay = (await repository.centreDays(
      centreId: 'C-SFAX',
    )).firstWhere((day) => day.date == date);
    expect(staffDay.times.map((time) => time.start), contains('16:00'));

    final bookingDay = (await repository.days(
      centreId: 'C-SFAX',
    )).firstWhere((day) => day.date == date);
    final created = bookingDay.times.firstWhere(
      (time) => time.start == '16:00',
    );
    expect(created.placesLeft, 3);
    expect(created.isFull, isFalse);
  });
}
