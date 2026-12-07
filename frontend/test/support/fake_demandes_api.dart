import 'package:blood_network/data/remote/demandes_api.dart';

class FakeDemandesApi implements DemandesApi {
  List<Map<String, dynamic>> requestRows = [];
  List<Map<String, dynamic>> stockRows = [];
  List<Map<String, dynamic>> compensationRows = [];
  List<Map<String, dynamic>> appealRows = [];
  Map<String, dynamic>? createdBody;
  Map<String, dynamic>? onPatch;
  Map<String, dynamic>? onCompensation;
  Map<String, dynamic>? openedAppealBody;
  String? closedAppealId;

  @override
  Future<Map<String, dynamic>> createRequest(Map<String, dynamic> body) async {
    createdBody = body;
    return requestRows.first;
  }

  @override
  Future<List<Map<String, dynamic>>> requests({
    String? statut,
    String? hopitalId,
  }) async => requestRows;

  @override
  Future<Map<String, dynamic>> request(String id) async =>
      requestRows.firstWhere((row) => '${row['id']}' == id);

  @override
  Future<Map<String, dynamic>> patchRequest(
    String id,
    Map<String, dynamic> body,
  ) async => onPatch ?? requestRows.first;

  @override
  Future<Map<String, dynamic>> addCompensation(
    String requestId,
    String numeroCertificat,
  ) async => onCompensation ?? {'id': requestId};

  @override
  Future<List<Map<String, dynamic>>> compensations(String requestId) async =>
      compensationRows;

  @override
  Future<List<Map<String, dynamic>>> appeals({String? statut}) async =>
      appealRows
          .where((row) => statut == null || row['statut'] == statut)
          .toList();

  @override
  Future<Map<String, dynamic>> openAppeal(Map<String, dynamic> body) async {
    openedAppealBody = body;
    return appealRows.first;
  }

  @override
  Future<Map<String, dynamic>> closeAppeal(String id) async {
    closedAppealId = id;
    return appealRows.firstWhere((row) => '${row['id']}' == id);
  }

  @override
  Stream<Map<String, dynamic>> stockEvents(String lieuId) =>
      const Stream<Map<String, dynamic>>.empty();

  @override
  Future<List<Map<String, dynamic>>> stockLevels({
    String? lieuId,
    String? groupeSanguin,
  }) async => stockRows
      .where((row) => lieuId == null || row['lieuId'] == lieuId)
      .toList();

  List<Map<String, dynamic>>? updatedThresholds;

  @override
  Future<List<Map<String, dynamic>>> updateThresholds(
    String lieuId,
    List<Map<String, dynamic>> seuils,
  ) async {
    updatedThresholds = seuils;
    return stockRows;
  }
}
