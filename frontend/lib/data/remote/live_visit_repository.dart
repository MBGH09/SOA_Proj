import 'dart:convert';

import '../../core/config/app_config.dart';
import '../../core/errors/api_error.dart';
import '../../core/session/donor_session.dart';
import '../../core/time/clock.dart';
import '../models/blood_group.dart';
import '../models/centre_day.dart';
import '../models/certificate.dart';
import '../models/visit.dart';
import '../repositories/visit_repository.dart';
import 'demandes_api.dart';
import 'donneurs_api.dart';

/// Donation visits through the Gateway.
///
/// The contract lists authorised visits (`GET /dons`), opens one
/// (`POST /dons`), completes reception (`POST /dons/{id}/reception`) and runs
/// the interview, collection and rest steps. The centre day is assembled from
/// those visits, the day's appointments and the centre's stock; nothing is
/// fabricated when an operation is missing.
class LiveVisitRepository implements VisitRepository {
  LiveVisitRepository(
    this._api, {
    required this.session,
    this.centreId = AppConfig.centreId,
    this.stockApi,
    this.clock = const SystemClock(),
  });

  final DonneursApi _api;
  final DonorSession session;
  final String centreId;
  final DemandesApi? stockApi;
  final Clock clock;

  @override
  Future<CentreDay> today({String? variant}) async {
    final now = clock.now();
    final day = _dateOnly(now);
    final date = _isoDate(day);

    final dons = await _api.dons(centreId: centreId, date: date);
    final appointments = await _api.appointments(
      centreId: centreId,
      date: date,
    );
    final centreName = await _centreName();

    final linked = <String>{
      for (final don in dons)
        if (don['rendezVous'] is Map) '${(don['rendezVous'] as Map)['id']}',
    };

    final agenda = <AgendaRow>[
      for (final don in dons)
        if (!_isTerminal('${don['etape']}')) _rowFromDon(don),
      for (final rdv in appointments)
        if (!linked.contains('${rdv['id']}') &&
            !_isCancelled('${rdv['statut']}'))
          _rowFromAppointment(
            rdv,
            now: now,
            cin: await _donorCin(rdv['donneurId']),
          ),
    ]..sort((a, b) => a.time.compareTo(b.time));

    final queue = <QueueEntry>[];
    for (final don in dons) {
      if ('${don['etape']}' != 'ACCUEIL') continue;
      final debut = _date('${don['dateDebut']}');
      final group = _donorGroup(don) ?? BloodGroup.oPos;
      queue.add(
        QueueEntry(
          reference: 'D-${don['id']}',
          bloodGroup: group,
          waitingMinutes: debut == null
              ? 0
              : now.difference(debut).inMinutes.clamp(0, 100000),
        ),
      );
    }

    final activeVisits = dons.where(
      (don) => !_isTerminal('${don['etape']}'),
    );
    final onlineVisits = activeVisits.where(
      (don) => _channelFromDon(don) == VisitChannel.online,
    );
    final unlinkedAppointments = appointments.where(
      (rdv) =>
          !linked.contains('${rdv['id']}') &&
          !_isCancelled('${rdv['statut']}'),
    );
    final onlineAppointments = unlinkedAppointments.where(
      (rdv) => '${rdv['canal']}' == 'EN_LIGNE',
    );
    final collected = dons.where(
      (don) => const {
        'PRELEVEMENT',
        'REPOS',
        'TERMINE',
      }.contains('${don['etape']}'),
    );

    final stock = await _stock(centreName);

    return CentreDay(
      centreName: centreName,
      date: day,
      stats: CentreDayStats(
        booked: dons.length + unlinkedAppointments.length,
        online: onlineVisits.length + onlineAppointments.length,
        walkIn: (activeVisits.length - onlineVisits.length) +
            (unlinkedAppointments.length - onlineAppointments.length),
        receptionDone: dons
            .where((don) => '${don['etape']}' != 'ACCUEIL')
            .length,
        inInterview: dons
            .where((don) => '${don['etape']}' == 'ENTRETIEN_MEDICAL')
            .length,
        unfit: dons.where((don) => '${don['etape']}' == 'REFUSE').length,
        collectedUnits: collected.length,
        collectedMl: collected.length * 450,
      ),
      agenda: List<AgendaRow>.unmodifiable(agenda),
      queue: List<QueueEntry>.unmodifiable(queue),
      stock: List<CentreStockLine>.unmodifiable(stock.lines),
      lowStockGroups: stock.low,
    );
  }

  @override
  Future<List<BoardColumn>> board({String? variant}) async {
    final dons = await _api.dons(centreId: centreId);
    final byStep = <VisitStep, List<Visit>>{
      for (final step in VisitStep.ordered) step: <Visit>[],
    };
    for (final don in dons) {
      final step = VisitStep.fromApi('${don['etape']}');
      if (step.isTerminal) continue;
      byStep[step]!.add(_visit(don));
    }
    return List<BoardColumn>.unmodifiable([
      for (final step in VisitStep.ordered)
        BoardColumn(step: step, visits: List<Visit>.unmodifiable(byStep[step]!)),
    ]);
  }

  @override
  Future<Visit> byId(String id, {String? variant}) async =>
      _visit(await _api.don(_numeric(id)));

  @override
  Future<Visit> start({
    required String cin,
    String? rendezVousId,
    String? variant,
  }) async {
    // A donor opens their own visit; a receptionist opens a walk-in and only
    // knows the CIN, so the donor directory resolves the id (exact CIN).
    final donorId = session.donorId ?? await _donorIdByCin(cin);
    if (donorId == null) {
      throw ApiError(
        status: 404,
        message: 'DONOR_NOT_FOUND',
        fieldErrors: {'cin': 'No donor matches ${cin.trim()}.'},
      );
    }
    final body = <String, dynamic>{
      'donneurId': _int(donorId),
      'centreId': _int(centreId),
      'cin': cin.trim(),
      if (rendezVousId != null) 'rendezVousId': _int(rendezVousId),
    };
    return _visit(await _api.createDon(body));
  }

  @override
  Future<Visit> recordReception(
    String visitId, {
    required String cin,
    required List<VisitQuestion> questionnaire,
    String? variant,
  }) async {
    final body = <String, dynamic>{'cin': cin.trim()};
    if (questionnaire.isNotEmpty) {
      body['questionnaire'] = jsonEncode([
        for (final question in questionnaire)
          {'label': question.label, 'answer': question.answer},
      ]);
    }
    return _visit(await _api.recordReception(_numeric(visitId), body));
  }

  @override
  Future<Visit> recordInterview(
    String visitId,
    VisitInterview interview, {
    String? variant,
  }) async => _visit(
    await _api.recordInterview(_numeric(visitId), interview.toJson()),
  );

  @override
  Future<Visit> recordCollection(
    String visitId,
    VisitCollection collection, {
    String? variant,
  }) async => _visit(
    await _api.recordCollection(_numeric(visitId), collection.toJson()),
  );

  @override
  Future<Visit> finishRest(
    String visitId, {
    required DateTime restStartedAt,
    required DateTime restEndsAt,
    String? variant,
  }) async {
    // `ReposRequest` takes the elapsed rest in minutes; the service checks the
    // configured minimum (`REPOS_MIN_MINUTES`, R9).
    final minutes = restEndsAt.difference(restStartedAt).inMinutes;
    return _visit(
      await _api.recordRest(_numeric(visitId), {
        'dureeMinutes': minutes < 0 ? 0 : minutes,
      }),
    );
  }

  /// An unfit decision ends the visit as `REFUSE` (R7): the interview
  /// operation records `decision = INAPTE` and the service moves the visit to
  /// its terminal state.
  @override
  Future<Visit> refuse(String visitId, {String? variant}) async => _visit(
    await _api.recordInterview(_numeric(visitId), {'decision': 'INAPTE'}),
  );

  @override
  Future<CentreDay> markAbsent(String reference, {String? variant}) async {
    await _api.markAbsence(_numeric(reference));
    return today();
  }

  // --- contract mapping -----------------------------------------------------

  Visit _visit(Map<String, dynamic> json) {
    final id = '${json['id']}';
    final step = VisitStep.fromApi('${json['etape']}');
    final decision = VisitDecision.fromApi(json['decision'] as String?);
    final rendezVous = json['rendezVous'] as Map<String, dynamic>?;
    final centre = json['centre'] as Map<String, dynamic>?;
    final donor = json['donneur'] as Map<String, dynamic>?;
    final startedAt = _date('${json['dateDebut']}');

    return Visit(
      id: id,
      donorName: donor == null
          ? 'Donor unavailable'
          : '${donor['prenom'] ?? ''} ${donor['nom'] ?? ''}'.trim(),
      bloodGroup: donor == null
          ? null
          : BloodGroup.fromApi('${donor['groupeSanguin']}'),
      centreName: centre?['nom'] as String? ?? 'Centre $centreId',
      channel: VisitChannel.fromApi(
        '${rendezVous?['canal'] ?? 'SUR_PLACE'}',
      ),
      step: step,
      startedAt: startedAt,
      questionnaire: const [],
      rendezVousReference: rendezVous == null
          ? null
          : 'RDV-${rendezVous['id']}',
      decision: decision,
      systolic: null,
      diastolic: null,
      haemoglobin: null,
      collectedAt: null,
      durationMinutes: null,
      volumeMl: null,
      nationalDonationNumber: json['numeroDonNational'] as String?,
      restStartedAt: null,
      restEndsAt: null,
      certificateStatus: json['certificatStatut'] == 'EMIS'
          ? CertificateStatus.issued
          : CertificateStatus.preparing,
      elapsedMinutes: startedAt == null
          ? null
          : clock.now().difference(startedAt).inMinutes,
    );
  }

  AgendaRow _rowFromDon(Map<String, dynamic> don) {
    final debut = _date('${don['dateDebut']}');
    return AgendaRow(
      time: debut == null ? '—' : _hhmm(debut),
      reference: 'D-${don['id']}',
      channel: _channelFromDon(don),
      status: _agendaFromStep('${don['etape']}'),
      cin: (don['donneur'] as Map<String, dynamic>?)?['cin'] as String?,
      visitId: '${don['id']}',
    );
  }

  AgendaRow _rowFromAppointment(
    Map<String, dynamic> rdv, {
    required DateTime now,
    String? cin,
  }) {
    final debut = _date('${rdv['debut']}');
    final fin = _date('${rdv['fin']}');
    // A planned appointment whose slot has already ended and for which no
    // visit was opened is a no-show candidate: the row offers the absence
    // action (`PLANIFIE` -> `ABSENT`, R23).
    final noShow = fin != null && now.isAfter(fin);
    return AgendaRow(
      time: debut == null ? '—' : _hhmm(debut),
      reference: 'RDV-${rdv['id']}',
      channel: VisitChannel.fromApi('${rdv['canal'] ?? 'EN_LIGNE'}'),
      status: noShow ? AgendaStatus.absent : AgendaStatus.waiting,
      cin: cin,
    );
  }

  VisitChannel _channelFromDon(Map<String, dynamic> don) {
    final rendezVous = don['rendezVous'] as Map<String, dynamic>?;
    return rendezVous == null
        ? VisitChannel.walkIn
        : VisitChannel.fromApi('${rendezVous['canal'] ?? 'EN_LIGNE'}');
  }

  BloodGroup? _donorGroup(Map<String, dynamic> don) {
    final donor = don['donneur'] as Map<String, dynamic>?;
    final value = donor?['groupeSanguin'];
    return value == null ? null : BloodGroup.fromApi('$value');
  }

  static AgendaStatus _agendaFromStep(String step) => switch (step) {
    'ENTRETIEN_MEDICAL' => AgendaStatus.interview,
    'PRELEVEMENT' => AgendaStatus.collected,
    'REPOS' => AgendaStatus.rest,
    _ => AgendaStatus.waiting,
  };

  static bool _isTerminal(String step) =>
      step == 'TERMINE' || step == 'REFUSE';

  static bool _isCancelled(String statut) =>
      statut == 'ANNULE' || statut == 'TERMINE' || statut == 'ABSENT';

  Future<String> _centreName() async {
    try {
      for (final centre in await _api.centres()) {
        if ('${centre['id']}' == centreId) {
          return centre['nom'] as String? ?? 'Centre $centreId';
        }
      }
    } on ApiError {
      // The name is cosmetic; the day still loads without it.
    }
    return 'Centre $centreId';
  }

  Future<String?> _donorIdByCin(String cin) async {
    try {
      final rows = await _api.donors(cin: cin.trim());
      return rows.isEmpty ? null : '${rows.first['id']}';
    } on ApiError {
      return null;
    }
  }

  Future<String?> _donorCin(Object? donorId) async {
    if (donorId == null) return null;
    try {
      return (await _api.donor('$donorId'))['cin'] as String?;
    } on ApiError {
      return null;
    }
  }

  Future<_CentreStock> _stock(String centreName) async {
    final api = stockApi;
    if (api == null) return const _CentreStock([], []);
    try {
      final raw = await api.stockLevels();
      // A centre and a stock place share no id (the two services seed
      // different keys), but the place names agree on the seeded data:
      // `CHU Habib Bourguiba` is `CHU Habib Bourguiba Sfax` in the stock
      // service. Match the longest common name, preferring an exact one.
      final wanted = centreName.toLowerCase().trim();
      bool matches(Map<String, dynamic> row) {
        final name = '${row['lieuNom'] ?? ''}'.toLowerCase().trim();
        if (name.isEmpty || wanted.isEmpty) return false;
        return name == wanted ||
            name.startsWith(wanted) ||
            wanted.startsWith(name);
      }

      final own = raw.where(matches).toList(growable: false);
      if (own.isEmpty) return const _CentreStock([], []);
      final byGroup = <BloodGroup, int>{};
      final low = <BloodGroup>{};
      for (final row in own) {
        final group = BloodGroup.fromApi('${row['groupeSanguin']}');
        if (group == null) continue;
        byGroup[group] = (byGroup[group] ?? 0) + (row['quantite'] as int? ?? 0);
        final quantity = row['quantite'] as int? ?? 0;
        final threshold = row['seuilAlerte'] as int? ?? 0;
        if (quantity < threshold) low.add(group);
      }
      final lines = [
        for (final entry in byGroup.entries)
          CentreStockLine(bloodGroup: entry.key, units: entry.value),
      ]..sort((a, b) => a.bloodGroup.index.compareTo(b.bloodGroup.index));
      return _CentreStock(
        lines,
        low.toList()..sort((a, b) => a.index.compareTo(b.index)),
      );
    } on ApiError {
      return const _CentreStock([], []);
    }
  }

  // --- helpers --------------------------------------------------------------

  static DateTime _dateOnly(DateTime value) =>
      DateTime(value.year, value.month, value.day);

  static String _isoDate(DateTime value) =>
      '${value.year.toString().padLeft(4, '0')}-'
      '${value.month.toString().padLeft(2, '0')}-'
      '${value.day.toString().padLeft(2, '0')}';

  static String _hhmm(DateTime value) =>
      '${value.hour.toString().padLeft(2, '0')}:'
      '${value.minute.toString().padLeft(2, '0')}';

  static DateTime? _date(String? value) {
    if (value == null || value.isEmpty || value == 'null') return null;
    return DateTime.tryParse(value)?.toLocal();
  }

  static int _int(String value) =>
      int.tryParse(value.replaceFirst(RegExp(r'^[^0-9]*'), '')) ??
      (throw const ApiError(status: 400, message: 'INVALID_ID'));

  static String _numeric(String value) =>
      value.replaceFirst(RegExp(r'^[^0-9]*'), '');
}

class _CentreStock {
  const _CentreStock(this.lines, this.low);

  final List<CentreStockLine> lines;
  final List<BloodGroup> low;
}
