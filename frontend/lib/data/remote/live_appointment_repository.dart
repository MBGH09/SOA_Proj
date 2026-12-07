import '../../core/errors/api_error.dart';
import '../../core/session/donor_session.dart';
import '../../core/time/clock.dart';
import '../models/appointment.dart';
import '../models/appointment_summary.dart';
import '../models/centre.dart';
import '../models/slot.dart';
import '../repositories/appointment_repository.dart';
import 'donneurs_api.dart';

/// Centres, slots and appointments through the Gateway (S1-02/S1-10).
///
/// The contract returns a `RendezVous` with `centreId` and `creneauId`, while
/// the screens show the centre name and the start time. The repository keeps a
/// small cache of the slots it has seen and resolves the rest lazily, so the
/// screens keep their existing model.
class LiveAppointmentRepository implements AppointmentRepository {
  LiveAppointmentRepository(
    this._api,
    this._session, {
    this.clock = const SystemClock(),
  });

  final DonneursApi _api;
  final DonorSession _session;
  final Clock clock;

  List<Centre>? _centres;
  final Map<String, Map<String, dynamic>> _creneaux = {};
  final Map<String, DateTime> _slotStarts = {};
  final Map<String, String> _slotCentres = {};

  // --- centres --------------------------------------------------------------

  @override
  Future<List<Centre>> centres() async {
    final cached = _centres;
    if (cached != null) return List<Centre>.unmodifiable(cached);
    final raw = await _api.centres();
    final centres = raw.map(_centreFromContract).toList(growable: false);
    _centres = centres;
    return List<Centre>.unmodifiable(centres);
  }

  // --- slots ----------------------------------------------------------------

  @override
  Future<List<SlotDay>> days({
    required String centreId,
    bool forMove = false,
  }) async {
    // Booking and moving both need the next seven days (S1-01).
    final today = _dateOnly(clock.now());
    final result = <SlotDay>[];
    for (var offset = 1; offset <= 7; offset++) {
      result.add(
        await _day(
          centreId,
          DateTime(today.year, today.month, today.day + offset),
        ),
      );
    }
    return result;
  }

  @override
  Future<List<SlotDay>> centreDays({required String centreId}) async {
    // The staff table also shows today.
    final today = _dateOnly(clock.now());
    final result = <SlotDay>[];
    for (var offset = 0; offset <= 6; offset++) {
      result.add(
        await _day(
          centreId,
          DateTime(today.year, today.month, today.day + offset),
        ),
      );
    }
    return result;
  }

  @override
  Future<SlotDay> createSlots({
    required String centreId,
    required DateTime date,
    required String from,
    required String to,
    required int capacity,
    SlotRepeat repeat = SlotRepeat.single,
    String? variant,
  }) async {
    final start = _minutes(from);
    final end = _minutes(to);
    if (start == null || end == null || end <= start) {
      throw const ApiError(
        status: 400,
        message: 'INVALID_RANGE',
        fieldErrors: {'range': 'The end time must be after the start time.'},
      );
    }

    final dates = switch (repeat) {
      SlotRepeat.single => [date],
      SlotRepeat.daily => [
        for (var i = 0; i < 7; i++)
          DateTime(date.year, date.month, date.day + i),
      ],
      SlotRepeat.weekly => [
        for (var i = 0; i < 4; i++)
          DateTime(date.year, date.month, date.day + i * 7),
      ],
    };

    final body = <Map<String, dynamic>>[];
    for (final day in dates) {
      for (var cursor = start; cursor < end; cursor += 60) {
        final next = cursor + 60 > end ? end : cursor + 60;
        body.add({
          'debut': _iso(day, cursor),
          'fin': _iso(day, next),
          'capacite': capacity,
        });
      }
    }

    final raw = await _api.createCreneaux(centreId, body);
    final times = <SlotTime>[];
    for (final item in raw) {
      _rememberCreneau(centreId, item);
      times.add(_slotTimeFromContract(item));
    }
    return SlotDay(date: date, times: times);
  }

  // --- appointments ---------------------------------------------------------

  @override
  Future<List<Appointment>> upcoming() => _appointments('PLANIFIE');

  @override
  Future<List<Appointment>> past() => _appointments('TERMINE');

  @override
  Future<AppointmentSummary> summary() async {
    final upcoming = await this.upcoming();
    final past = await this.past();
    final donations =
        past
            .where((item) => item.status == AppointmentStatus.completed)
            .where((item) => (item.collectedAt ?? item.startsAt) != null)
            .toList()
          ..sort((a, b) {
            final left = a.collectedAt ?? a.startsAt!;
            final right = b.collectedAt ?? b.startsAt!;
            return right.compareTo(left);
          });

    return AppointmentSummary(
      totalDonations: past
          .where((item) => item.status == AppointmentStatus.completed)
          .length,
      lastDonation: donations.isEmpty
          ? null
          : (donations.first.collectedAt ?? donations.first.startsAt),
      nextAt: upcoming.isEmpty ? null : upcoming.first.startsAt,
      certificateReady: false,
    );
  }

  @override
  Future<Appointment> book({
    required String centreId,
    required DateTime startsAt,
    String? variant,
  }) async {
    final creneauId = await _findCreneauId(centreId, startsAt);
    final json = await _api.createAppointment({
      'donneurId': _donorId(),
      'centreId': int.tryParse(centreId) ?? centreId,
      'creneauId': creneauId,
      'canal': 'EN_LIGNE',
    });
    return _appointmentFromContract(
      json,
      centre: await _centreById(centreId),
      startsAt: startsAt,
    );
  }

  @override
  Future<Appointment> move({
    required String appointmentId,
    required DateTime startsAt,
    String? variant,
  }) async {
    final current = await _api.appointment(appointmentId);
    final centreId = '${current['centreId']}';
    final creneauId = await _findCreneauId(centreId, startsAt);
    final json = await _api.patchAppointment(appointmentId, {
      'creneauId': creneauId,
    });
    return _appointmentFromContract(
      json,
      centre: await _centreById(centreId),
      startsAt: startsAt,
    );
  }

  @override
  Future<void> cancel(String appointmentId) async {
    await _api.cancelAppointment(appointmentId);
  }

  // --- contract mapping -----------------------------------------------------

  Future<List<Appointment>> _appointments(String statut) async {
    final raw = await _api.appointments(statut: statut);
    final result = <Appointment>[];
    for (final json in raw) {
      result.add(await _appointmentFromContract(json));
    }
    return List<Appointment>.unmodifiable(result);
  }

  Future<Appointment> _appointmentFromContract(
    Map<String, dynamic> json, {
    Centre? centre,
    DateTime? startsAt,
  }) async {
    final centreId = '${json['centreId']}';
    final resolvedCentre = centre ?? await _centreById(centreId);
    // `RendezVous` now carries the slot start and the centre name, so the
    // list no longer needs an extra call per appointment.
    final embeddedStart = json['debut'] == null
        ? null
        : DateTime.tryParse('${json['debut']}')?.toLocal();
    final resolvedStart =
        startsAt ??
        embeddedStart ??
        await _startFor(centreId, '${json['creneauId']}');
    final resolvedName = json['centreNom'] as String? ?? resolvedCentre.name;

    return Appointment(
      id: 'RDV-${json['id']}',
      centreName: resolvedName,
      centreKind: resolvedCentre.kind,
      startsAt: resolvedStart,
      channel: BookingChannel.fromApi(json['canal'] as String? ?? 'EN_LIGNE'),
      component: 'Whole blood',
      volumeMl: 450,
      status: AppointmentStatus.fromApi(
        json['statut'] as String? ?? 'PLANIFIE',
      ),
    );
  }

  Centre _centreFromContract(Map<String, dynamic> json) => Centre(
    id: '${json['id']}',
    name: json['nom'] as String,
    // The contract carries no street address, closing time or distance yet;
    // these are display-only fields (documented as contract gaps).
    address: '—',
    city: (json['ville'] as String?) ?? '',
    kind: _kindFromContract(json['type'] as String?),
    openUntil: '—',
    distanceKm: 0,
  );

  SlotTime _slotTimeFromContract(Map<String, dynamic> json) {
    final debut = DateTime.parse(json['debut'] as String).toLocal();
    final fin = DateTime.parse(json['fin'] as String).toLocal();
    return SlotTime(
      start: _hhmm(debut),
      end: _hhmm(fin),
      capacity: json['capacite'] as int? ?? 4,
      placesLeft: json['placesRestantes'] as int? ?? 0,
    );
  }

  CentreKind _kindFromContract(String? type) => switch (type) {
    'BANQUE_HOPITAL' || 'CLINIQUE_SANS_STOCK' => CentreKind.hospitalBank,
    'COLLECTE_MOBILE' => CentreKind.mobileCollection,
    _ => CentreKind.permanent,
  };

  Future<SlotDay> _day(String centreId, DateTime date) async {
    final raw = await _api.creneaux(centreId, date);
    final times = <SlotTime>[];
    for (final item in raw) {
      _rememberCreneau(centreId, item);
      times.add(_slotTimeFromContract(item));
    }
    return SlotDay(date: date, times: times);
  }

  void _rememberCreneau(String centreId, Map<String, dynamic> json) {
    final id = '${json['id']}';
    _creneaux[id] = json;
    _slotCentres[id] = centreId;
    final debut = DateTime.tryParse('${json['debut']}');
    if (debut != null) _slotStarts[id] = debut;
  }

  Future<Object> _findCreneauId(String centreId, DateTime startsAt) async {
    final wanted = _timeKey(startsAt);
    Object? found = _lookupCached(centreId, wanted);
    if (found != null) return found;

    await _day(centreId, _dateOnly(startsAt));
    found = _lookupCached(centreId, wanted);
    if (found != null) return found;

    throw const ApiError(
      status: 409,
      message: 'SLOT_FULL',
      fieldErrors: {'slot': 'That time is full. Choose another slot.'},
    );
  }

  Object? _lookupCached(String centreId, String wanted) {
    for (final entry in _slotStarts.entries) {
      if (_slotCentres[entry.key] != centreId) continue;
      if (_timeKey(entry.value.toLocal()) != wanted) continue;
      return int.tryParse(entry.key) ?? entry.key;
    }
    return null;
  }

  /// The start of a slot, or null when it cannot be known.
  ///
  /// `RendezVous` carries `creneauId`, not the slot start. The cache and the
  /// window around today resolve the usual cases; an older visit may still be
  /// outside it. Returning null keeps the screens honest — the previous
  /// `clock.now()` fallback made an old donation look like it happened today.
  Future<DateTime?> _startFor(String centreId, String creneauId) async {
    final cached = _slotStarts[creneauId];
    if (cached != null) return cached.toLocal();

    final today = _dateOnly(clock.now());
    for (var offset = -7; offset <= 7; offset++) {
      final day = DateTime(today.year, today.month, today.day + offset);
      await _day(centreId, day);
      final found = _slotStarts[creneauId];
      if (found != null) return found.toLocal();
    }
    return null;
  }

  Future<Centre> _centreById(String id) async {
    final centres = await this.centres();
    for (final centre in centres) {
      if (centre.id == id) return centre;
    }
    return Centre(
      id: id,
      name: 'Centre $id',
      address: '—',
      city: '',
      kind: CentreKind.permanent,
      openUntil: '—',
      distanceKm: 0,
    );
  }

  Object _donorId() {
    final id = _session.donorId;
    if (id == null) {
      throw const ApiError(
        status: 401,
        message: 'NO_DONOR_IN_SESSION',
        fieldErrors: {'donor': 'Register a donor before booking.'},
      );
    }
    return int.tryParse(id) ?? id;
  }

  // --- small helpers --------------------------------------------------------

  static DateTime _dateOnly(DateTime value) =>
      DateTime(value.year, value.month, value.day);

  static String _hhmm(DateTime value) =>
      '${value.hour.toString().padLeft(2, '0')}:'
      '${value.minute.toString().padLeft(2, '0')}';

  static String _timeKey(DateTime value) =>
      '${value.year}-${value.month}-${value.day}-${_hhmm(value)}';

  static int? _minutes(String value) {
    final parts = value.split(':');
    if (parts.length != 2) return null;
    final hour = int.tryParse(parts[0]);
    final minute = int.tryParse(parts[1]);
    if (hour == null || minute == null) return null;
    return hour * 60 + minute;
  }

  static String _iso(DateTime date, int minutes) => DateTime(
    date.year,
    date.month,
    date.day,
    minutes ~/ 60,
    minutes % 60,
  ).toIso8601String();
}
