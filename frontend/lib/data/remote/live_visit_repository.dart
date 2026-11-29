import '../../core/errors/api_error.dart';
import '../../core/session/donor_session.dart';
import '../../core/config/app_config.dart';
import '../models/centre_day.dart';
import '../models/certificate.dart';
import '../models/visit.dart';
import '../repositories/visit_repository.dart';
import 'donneurs_api.dart';

/// Live donation-visit operations supported by OpenAPI. The contract has no
/// centre agenda/board, no donor lookup by CIN and no absence operation, so
/// those views/actions fail explicitly instead of returning mock fixture data.
class LiveVisitRepository implements VisitRepository {
  LiveVisitRepository(
    this._api, {
    required this.session,
    this.centreId = AppConfig.centreId,
  });

  final DonneursApi _api;
  final DonorSession session;
  final String centreId;

  @override
  Future<CentreDay> today({String? variant}) async =>
      throw contractGap('The contract has no centre-day agenda endpoint.');

  @override
  Future<List<BoardColumn>> board({String? variant}) async =>
      throw contractGap('The contract has no open donation-board endpoint.');

  @override
  Future<Visit> byId(String id, {String? variant}) async =>
      _visit(await _api.don(_id(id)));

  @override
  Future<Visit> start({
    required String cin,
    String? rendezVousId,
    String? variant,
  }) async {
    final donorId = session.donorId;
    if (donorId == null) {
      throw const ApiError(status: 401, message: 'NO_DONOR_IN_SESSION');
    }
    // `DonRequest.questionnaire` is arbitrary JSON, but its answer schema is
    // not prescribed by the contract. Empty responses are not safe to invent.
    throw contractGap(
      'Starting a visit requires a donor id and questionnaire contract mapping.',
      field: 'visit',
    );
  }

  @override
  Future<Visit> recordReception(
    String visitId, {
    required String cin,
    required List<VisitQuestion> questionnaire,
    String? variant,
  }) async => throw contractGap(
    'Reception is recorded by POST /dons; the contract has no reception update.',
  );

  @override
  Future<Visit> recordInterview(
    String visitId,
    VisitInterview interview, {
    String? variant,
  }) async =>
      _visit(await _api.recordInterview(_id(visitId), interview.toJson()));

  @override
  Future<Visit> recordCollection(
    String visitId,
    VisitCollection collection, {
    String? variant,
  }) async =>
      _visit(await _api.recordCollection(_id(visitId), collection.toJson()));

  @override
  Future<Visit> finishRest(
    String visitId, {
    required DateTime restStartedAt,
    required DateTime restEndsAt,
    String? variant,
  }) async => _visit(
    await _api.recordRest(_id(visitId), {
      'debutRepos': restStartedAt.toUtc().toIso8601String(),
      'finRepos': restEndsAt.toUtc().toIso8601String(),
    }),
  );

  @override
  Future<Visit> refuse(String visitId, {String? variant}) async =>
      throw contractGap(
        'The contract records refusal through the interview decision INAPTE.',
      );

  @override
  Future<CentreDay> markAbsent(String reference, {String? variant}) async =>
      throw contractGap('The contract has no absent-appointment operation.');

  Visit _visit(Map<String, dynamic> json) {
    final id = '${json['id']}';
    final step = VisitStep.fromApi('${json['etape']}');
    final decision = VisitDecision.fromApi(json['decision'] as String?);
    final entretien = json['entretien'] as Map<String, dynamic>?;
    final centre = json['centreId'] == null ? centreId : '${json['centreId']}';
    DateTime? time(String key) {
      final value = json[key];
      return value == null ? null : DateTime.tryParse('$value')?.toLocal();
    }

    return Visit(
      id: id,
      donorName: 'Donor details unavailable',
      bloodGroup: null,
      centreName: 'Centre $centre',
      channel: json['rendezVousId'] == null
          ? VisitChannel.walkIn
          : VisitChannel.online,
      step: step,
      startedAt: null,
      questionnaire: const [],
      decision: decision,
      systolic: entretien?['tensionSystolique'] as int?,
      diastolic: entretien?['tensionDiastolique'] as int?,
      haemoglobin: (entretien?['hemoglobineGdl'] as num?)?.toDouble(),
      collectedAt: null,
      durationMinutes: json['dureeMinutes'] as int?,
      volumeMl: json['volumeMl'] as int?,
      nationalDonationNumber: json['numeroDonNational'] as String?,
      restStartedAt: time('debutRepos'),
      restEndsAt: time('finRepos'),
      certificateStatus: json['certificatStatut'] == null
          ? CertificateStatus.preparing
          : CertificateStatus.fromApi(
              json['certificatStatut'] == 'EMIS' ? 'EMIS' : 'EN_PREPARATION',
            ),
    );
  }

  static String _id(String id) => id.replaceFirst(RegExp(r'^[^0-9]*'), '');
}

ApiError contractGap(String message, {String field = 'service'}) => ApiError(
  status: 501,
  message: 'CONTRACT_GAP',
  fieldErrors: {field: message},
);
