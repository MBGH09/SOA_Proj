import 'package:blood_network/data/remote/donneurs_api.dart';

/// Test double for [DonneursApi]: the live repositories only see JSON, so the
/// Gateway is replaced by the functions a test sets.
class FakeDonneursApi implements DonneursApi {
  Map<String, dynamic> Function(Map<String, dynamic> body)? onRegister;
  Map<String, dynamic> Function(String donorId)? onEligibility;
  List<Map<String, dynamic>> centresResponse = const [];
  List<Map<String, dynamic>> Function(String centreId, DateTime date)?
  onCreneaux;
  List<Map<String, dynamic>> Function(
    String centreId,
    List<Map<String, dynamic>> body,
  )?
  onCreateCreneaux;
  Map<String, dynamic> Function(Map<String, dynamic> body)? onCreateAppointment;
  Map<String, dynamic> Function(String id, Map<String, dynamic> body)?
  onPatchAppointment;
  Map<String, dynamic> Function(String id)? onAppointment;
  List<Map<String, dynamic>> Function({
    String? statut,
    String? date,
    String? centreId,
  })?
  onAppointments;
  List<Map<String, dynamic>> Function({
    String? groupe,
    String? ville,
    String? cin,
    int? page,
    int? size,
  })?
  onDonors;
  List<Map<String, dynamic>> donsResponse = const [];
  Map<String, dynamic> Function(String id, Map<String, dynamic> body)?
  onRecordReception;
  String? absentId;
  String? cancelledId;
  Map<String, dynamic> Function(String id)? onCertificate;
  List<Map<String, dynamic>> deferralsResponse = const [];
  Map<String, dynamic> Function(String numero)? onVerify;
  List<int> pdfBytes = const [];
  Map<String, dynamic> Function(Map<String, dynamic>)? onCreateDon;
  Map<String, dynamic> Function(String id)? onDon;
  Map<String, dynamic> Function(String id, Map<String, dynamic>)?
  onRecordInterview;
  Map<String, dynamic> Function(String id, Map<String, dynamic>)?
  onRecordCollection;
  Map<String, dynamic> Function(String id, Map<String, dynamic>)? onRecordRest;
  Map<String, dynamic> Function(String donorId, Map<String, dynamic>)?
  onAddDeferral;

  @override
  Future<Map<String, dynamic>> register(Map<String, dynamic> body) async =>
      onRegister!(body);

  @override
  Future<List<Map<String, dynamic>>> donors({
    String? groupe,
    String? ville,
    String? cin,
    int? page,
    int? size,
  }) async =>
      onDonors?.call(
        groupe: groupe,
        ville: ville,
        cin: cin,
        page: page,
        size: size,
      ) ??
      const [];

  Map<String, dynamic>? donorResponse;

  @override
  Future<Map<String, dynamic>> donor(String donorId) async =>
      donorResponse ?? (throw UnimplementedError());

  @override
  Future<Map<String, dynamic>> eligibility(String donorId) async =>
      onEligibility!(donorId);

  @override
  Future<List<Map<String, dynamic>>> centres() async => centresResponse;

  @override
  Future<List<Map<String, dynamic>>> creneaux(
    String centreId,
    DateTime date,
  ) async => onCreneaux?.call(centreId, date) ?? const [];

  @override
  Future<List<Map<String, dynamic>>> createCreneaux(
    String centreId,
    List<Map<String, dynamic>> body,
  ) async => onCreateCreneaux?.call(centreId, body) ?? const [];

  @override
  Future<List<Map<String, dynamic>>> appointments({
    String? statut,
    String? date,
    String? centreId,
  }) async =>
      onAppointments?.call(statut: statut, date: date, centreId: centreId) ??
      const [];

  @override
  Future<Map<String, dynamic>> appointment(String id) async =>
      onAppointment!(id);

  @override
  Future<Map<String, dynamic>> createAppointment(
    Map<String, dynamic> body,
  ) async => onCreateAppointment!(body);

  @override
  Future<Map<String, dynamic>> patchAppointment(
    String id,
    Map<String, dynamic> body,
  ) async => onPatchAppointment!(id, body);

  @override
  Future<Map<String, dynamic>> verifyCertificate(String numero) async =>
      onVerify!(numero);

  @override
  Future<List<int>> certificatePdf(String donationId) async => pdfBytes;

  @override
  Future<Map<String, dynamic>> createDon(Map<String, dynamic> body) async =>
      onCreateDon!(body);

  @override
  Future<List<Map<String, dynamic>>> dons({
    String? donneurId,
    String? centreId,
    String? date,
    String? etape,
  }) async => donsResponse;

  @override
  Future<Map<String, dynamic>> don(String id) async => onDon!(id);

  @override
  Future<Map<String, dynamic>> recordReception(
    String id,
    Map<String, dynamic> body,
  ) async => onRecordReception!(id, body);

  @override
  Future<Map<String, dynamic>> cancelAppointment(String id) async {
    cancelledId = id;
    return const {'id': 1, 'statut': 'ANNULE'};
  }

  @override
  Future<Map<String, dynamic>> markAbsence(String id) async {
    absentId = id;
    return const {'id': 1, 'statut': 'ABSENT'};
  }

  @override
  Future<Map<String, dynamic>> certificate(String donationId) async =>
      onCertificate!(donationId);

  @override
  Future<List<Map<String, dynamic>>> deferrals(String donorId) async =>
      deferralsResponse;

  @override
  Future<Map<String, dynamic>> recordInterview(
    String id,
    Map<String, dynamic> body,
  ) async => onRecordInterview!(id, body);

  @override
  Future<Map<String, dynamic>> recordCollection(
    String id,
    Map<String, dynamic> body,
  ) async => onRecordCollection!(id, body);

  @override
  Future<Map<String, dynamic>> recordRest(
    String id,
    Map<String, dynamic> body,
  ) async => onRecordRest!(id, body);

  @override
  Future<Map<String, dynamic>> addDeferral(
    String donorId,
    Map<String, dynamic> body,
  ) async => onAddDeferral!(donorId, body);
}
